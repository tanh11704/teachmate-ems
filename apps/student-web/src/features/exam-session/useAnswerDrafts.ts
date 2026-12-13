import { useEffect, useEffectEvent, useLayoutEffect, useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import {
  readAnswerConflict,
  type AttemptAnswerReceipt,
  type ExamAnswerApi,
  type StudentAttempt,
} from "./api";
import { draftFromAnswer, isAnswered, sameAnswer, toRequest, type AnswerDraft } from "./answers";

export type DraftState = {
  draft: AnswerDraft | null;
  saved: AttemptAnswerReceipt | null;
  version: number;
  status: "idle" | "dirty" | "saving" | "saved" | "error" | "conflict" | "restored";
  error?: string;
  networkError?: boolean;
  revision: number;
};

type ExamState = {
  drafts: Record<string, DraftState>;
  index: number;
  locked: boolean;
  consentError?: string;
};

const TEXT_AUTOSAVE_DELAY = 600;

export function questionStatus(item: StudentAttempt["items"][number], state: DraftState) {
  if (state.status === "conflict") return "xung đột";
  if (state.status === "error" || state.status === "dirty") return "chưa lưu";
  if (isAnswered(state.draft, item)) return "đã trả lời";
  if (state.draft) return "đang làm";
  return "chưa trả lời";
}

function serverDraft(item: StudentAttempt["items"][number]): DraftState {
  return {
    draft: draftFromAnswer(item),
    saved: item.answer ?? null,
    version: item.answerVersion ?? item.answer?.version ?? 0,
    status: item.answer ? "saved" : "idle",
    revision: 0,
  };
}

function restoreDraft(local: DraftState, received: DraftState): DraftState {
  if (received.version < local.version) return local;
  if (received.version === local.version && !local.networkError) return local;
  let status = received.status;
  if (local.status === "conflict") {
    status = "conflict";
  } else if (local.networkError && !sameAnswer(local.draft, received.draft)) {
    status = received.version === local.version ? "restored" : "conflict";
  }
  return { ...received, revision: local.revision, status };
}

function initialState(attempt: StudentAttempt): ExamState {
  return {
    index: 0,
    locked:
      attempt.status !== "IN_PROGRESS" ||
      Date.parse(attempt.serverTime) >= Date.parse(attempt.deadline),
    drafts: Object.fromEntries(attempt.items.map((item) => [item.questionId, serverDraft(item)])),
  };
}

export function useAnswerDrafts(
  attempt: StudentAttempt,
  api: ExamAnswerApi,
  deadlineReached = false,
  reconnectedAttempt?: StudentAttempt,
) {
  const [state, setState] = useState(() => initialState(attempt));
  // Blur, Enter and a navigation click can occur before React renders again.
  const latest = useRef(state);
  const inFlight = useRef(new Set<string>());
  const queued = useRef(new Set<string>());
  const recovering = useRef(new Map<string, DraftState>());
  const timers = useRef(new Map<string, ReturnType<typeof setTimeout>>());
  const activeApi = useRef<ExamAnswerApi | null>(null);
  const deadlineLock = useRef(deadlineReached);

  useLayoutEffect(() => {
    deadlineLock.current = deadlineReached;
  }, [deadlineReached]);

  useLayoutEffect(() => {
    activeApi.current = api;
  }, [api]);

  useLayoutEffect(() => {
    const pendingTimers = timers.current;
    return () => {
      activeApi.current = null;
      for (const timer of pendingTimers.values()) clearTimeout(timer);
      pendingTimers.clear();
    };
  }, []);

  function isLocked() {
    return deadlineLock.current || latest.current.locked;
  }

  function update(next: ExamState) {
    latest.current = next;
    setState(next);
  }

  function updateDraft(id: string, next: DraftState) {
    update({ ...latest.current, drafts: { ...latest.current.drafts, [id]: next } });
  }

  function cancelTimer(id: string) {
    clearTimeout(timers.current.get(id));
    timers.current.delete(id);
  }

  function showConflict(
    id: string,
    { draft, saved, version }: Pick<DraftState, "draft" | "saved" | "version">,
  ) {
    cancelTimer(id);
    queued.current.delete(id);
    updateDraft(id, {
      ...latest.current.drafts[id],
      draft,
      saved,
      version,
      status: "conflict",
      error: undefined,
      networkError: false,
    });
  }

  function lock() {
    if (latest.current.locked) return;
    queued.current.clear();
    recovering.current.clear();
    for (const id of timers.current.keys()) cancelTimer(id);
    const drafts = Object.fromEntries(
      Object.entries(latest.current.drafts).map(([id, draft]) => [
        id,
        draft.status === "saving" || draft.status === "dirty"
          ? { ...draft, status: "error" as const }
          : draft,
      ]),
    );
    update({ ...latest.current, drafts, locked: true });
  }

  const reconcile = useEffectEvent((server: StudentAttempt) => {
    const drafts = { ...latest.current.drafts };
    const serverLocked = server.status !== "IN_PROGRESS";
    for (const item of server.items) {
      const id = item.questionId;
      const local = drafts[id];
      const received = serverDraft(item);
      if (!local) continue;
      if (serverLocked && received.version >= local.version) {
        drafts[id] = received;
      } else if (inFlight.current.has(id)) {
        recovering.current.set(id, received);
      } else if (local.status !== "dirty") {
        drafts[id] = restoreDraft(local, received);
      }
    }
    update({ ...latest.current, drafts });
    if (serverLocked) lock();
  });

  useEffect(() => {
    if (reconnectedAttempt) reconcile(reconnectedAttempt);
  }, [reconnectedAttempt]);

  function write(id: string) {
    const client = activeApi.current;
    if (!client || isLocked()) return;
    cancelTimer(id);
    if (inFlight.current.has(id)) {
      queued.current.add(id);
      return;
    }

    const snapshot = latest.current.drafts[id];
    inFlight.current.add(id);
    updateDraft(id, { ...snapshot, status: "saving", error: undefined, networkError: false });

    async function send(client: ExamAnswerApi) {
      try {
        const saved = snapshot.draft
          ? await client.saveAnswer(attempt.attemptId, id, {
              ...toRequest(snapshot.draft),
              expectedVersion: snapshot.version,
            })
          : await client.clearAnswer(attempt.attemptId, id, snapshot.version);
        if (!activeApi.current || latest.current.locked) return;
        const received = recovering.current.get(id);
        if (received && received.version > saved.version) {
          showConflict(id, received);
          return;
        }
        const current = latest.current.drafts[id];
        update({
          ...latest.current,
          consentError: undefined,
          drafts: {
            ...latest.current.drafts,
            [id]: {
              ...current,
              saved,
              version: saved.version,
              status: current.revision === snapshot.revision ? "saved" : current.status,
            },
          },
        });
      } catch (error: unknown) {
        queued.current.delete(id);
        if (!activeApi.current || latest.current.locked) return;
        if (
          error instanceof ApiError &&
          error.status === 409 &&
          error.code === "ATTEMPT_NOT_IN_PROGRESS"
        ) {
          lock();
          return;
        }
        if (
          error instanceof ApiError &&
          error.status === 403 &&
          error.code === "GUARDIAN_CONSENT_REQUIRED"
        ) {
          const current = latest.current.drafts[id];
          update({
            ...latest.current,
            consentError: error.message,
            drafts: {
              ...latest.current.drafts,
              [id]:
                current.revision === snapshot.revision
                  ? { ...current, status: "error", error: error.message }
                  : current,
            },
          });
          return;
        }
        const current = latest.current.drafts[id];
        const conflict = readAnswerConflict(error);
        const received = recovering.current.get(id);
        if (conflict) {
          if (received && received.version > conflict.version) {
            showConflict(id, received);
            return;
          }
          const item = attempt.items.find((candidate) => candidate.questionId === id);
          showConflict(id, {
            draft: item ? draftFromAnswer(item, conflict.answer) : null,
            saved: conflict.savedAt
              ? { questionId: id, version: conflict.version, updatedAt: conflict.savedAt }
              : null,
            version: conflict.version,
          });
        } else {
          cancelTimer(id);
          const failed: DraftState = {
            ...current,
            status: "error",
            error: error instanceof ApiError ? error.message : undefined,
            networkError: !(error instanceof ApiError) || error.status === 0,
          };
          updateDraft(
            id,
            received && failed.networkError ? restoreDraft(failed, received) : failed,
          );
        }
      } finally {
        inFlight.current.delete(id);
        recovering.current.delete(id);
        if (queued.current.delete(id)) write(id);
      }
    }

    void send(client);
  }

  function edit(id: string, draft: AnswerDraft | null) {
    const current = latest.current.drafts[id];
    updateDraft(id, {
      ...current,
      draft,
      revision: current.revision + 1,
      status: "dirty",
      error: undefined,
      networkError: false,
    });
  }

  function select(id: string, draft: AnswerDraft) {
    if (isLocked()) return;
    edit(id, draft);
    write(id);
    return true;
  }

  function chooseStatement(id: string, key: string, value: boolean) {
    const draft = latest.current.drafts[id].draft;
    const statements = draft?.kind === "trueFalse" ? draft.statements : {};
    const next = { ...statements, [key]: value };
    if (select(id, { kind: "trueFalse", statements: next })) return next;
  }

  function changeText(id: string, text: string) {
    if (isLocked()) return;
    const current = latest.current.drafts[id].draft;
    if ((current?.kind === "text" ? current.text : "") === text) return;
    edit(id, text ? { kind: "text", text } : null);
    cancelTimer(id);
    timers.current.set(
      id,
      setTimeout(() => saveDirty(id), TEXT_AUTOSAVE_DELAY),
    );
    return true;
  }

  function clear(id: string) {
    const current = latest.current.drafts[id];
    // Clicking clear moves focus out of a short answer and may start its blur save.
    if (isLocked() || (current.status === "saving" && current.draft?.kind !== "text")) {
      return;
    }
    edit(id, null);
    write(id);
    return true;
  }

  function saveDirty(id: string) {
    cancelTimer(id);
    const current = latest.current.drafts[id];
    if (isLocked() || current.status !== "dirty") return;
    if (!current.draft && !current.saved && current.version === 0 && !inFlight.current.has(id)) {
      updateDraft(id, { ...current, status: "idle" });
      return;
    }
    write(id);
  }

  function goTo(index: number) {
    const current = latest.current.index;
    if (index === current || index < 0 || index >= attempt.items.length) return;
    saveDirty(attempt.items[current].questionId);
    update({ ...latest.current, index });
  }

  function prepareSubmission() {
    if (isLocked()) return null;
    const entries = Object.entries(latest.current.drafts);
    for (const [id, draft] of entries) {
      if (draft.status === "dirty") saveDirty(id);
    }
    const drafts = Object.entries(latest.current.drafts);
    if (drafts.some(([, draft]) => ["dirty", "saving", "error"].includes(draft.status))) {
      return null;
    }
    return Object.fromEntries(
      drafts.filter(([, draft]) => draft.version > 0).map(([id, draft]) => [id, draft.version]),
    );
  }

  const supported = attempt.items.filter((item) => item.type !== "ESSAY");
  return {
    ...state,
    locked: deadlineReached || state.locked,
    current: attempt.items[state.index],
    answered: supported.filter((item) => {
      const draft = state.drafts[item.questionId];
      return draft.status !== "error" && isAnswered(draft.draft, item);
    }).length,
    total: supported.length,
    select,
    chooseStatement,
    changeText,
    clear,
    saveDirty,
    retry: write,
    prepareSubmission,
    goTo,
    lock,
  };
}

export type AnswerWorkspace = ReturnType<typeof useAnswerDrafts>;
