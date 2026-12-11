import { useLayoutEffect, useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import type { AttemptAnswerReceipt, ExamAnswerApi, StudentAttempt } from "./api";
import { draftFromAnswer, isAnswered, toRequest, type AnswerDraft } from "./answers";

export type DraftState = {
  draft: AnswerDraft | null;
  saved: AttemptAnswerReceipt | null;
  status: "idle" | "dirty" | "saving" | "saved" | "error";
  error?: string;
  revision: number;
};

type ExamState = {
  drafts: Record<string, DraftState>;
  index: number;
  locked: boolean;
};

export function questionStatus(item: StudentAttempt["items"][number], state: DraftState) {
  if (state.status === "error" || state.status === "dirty") return "chưa lưu";
  if (isAnswered(state.draft, item)) return "đã trả lời";
  if (state.draft) return "đang làm";
  return "chưa trả lời";
}

function initialState(attempt: StudentAttempt): ExamState {
  return {
    index: 0,
    locked:
      attempt.status === "EXPIRED" ||
      Date.parse(attempt.serverTime) >= Date.parse(attempt.deadline),
    drafts: Object.fromEntries(
      attempt.items.map((item) => [
        item.questionId,
        {
          draft: draftFromAnswer(item),
          saved: item.answer ?? null,
          status: item.answer ? "saved" : "idle",
          revision: 0,
        },
      ]),
    ),
  };
}

export function useAnswerDrafts(
  attempt: StudentAttempt,
  api: ExamAnswerApi,
  deadlineReached = false,
) {
  const [state, setState] = useState(() => initialState(attempt));
  // Blur, Enter and a navigation click can occur before React renders again.
  const latest = useRef(state);
  const writes = useRef(new Map<string, Promise<void>>());
  const activeApi = useRef<ExamAnswerApi | null>(null);
  const deadlineLock = useRef(deadlineReached);

  useLayoutEffect(() => {
    deadlineLock.current = deadlineReached;
  }, [deadlineReached]);

  function isLocked() {
    return deadlineLock.current || latest.current.locked;
  }

  useLayoutEffect(() => {
    activeApi.current = api;
    return () => {
      activeApi.current = null;
    };
  }, [api]);

  function update(next: ExamState) {
    latest.current = next;
    setState(next);
  }

  function updateDraft(id: string, next: DraftState) {
    update({ ...latest.current, drafts: { ...latest.current.drafts, [id]: next } });
  }

  function lock() {
    if (!latest.current.locked) update({ ...latest.current, locked: true });
  }

  function write(id: string) {
    const snapshot = latest.current.drafts[id];
    if (isLocked() || snapshot.status === "saving") return;
    updateDraft(id, { ...snapshot, status: "saving", error: undefined });

    function rejectExpiredDraft() {
      const current = latest.current.drafts[id];
      if (current.revision === snapshot.revision) {
        updateDraft(id, { ...current, status: "error", error: "Đã hết giờ lưu câu trả lời." });
      }
    }

    async function send() {
      const client = activeApi.current;
      if (!client) return;
      if (isLocked()) {
        rejectExpiredDraft();
        return;
      }
      try {
        const saved = snapshot.draft
          ? await client.saveAnswer(attempt.attemptId, id, toRequest(snapshot.draft))
          : await client.clearAnswer(attempt.attemptId, id);
        if (!activeApi.current) return;
        const current = latest.current.drafts[id];
        updateDraft(
          id,
          current.revision === snapshot.revision
            ? { ...current, saved, status: "saved" }
            : { ...current, saved },
        );
      } catch (error: unknown) {
        if (!activeApi.current) return;
        if (
          error instanceof ApiError &&
          error.status === 409 &&
          error.code === "ATTEMPT_NOT_IN_PROGRESS"
        ) {
          lock();
          rejectExpiredDraft();
          return;
        }
        const current = latest.current.drafts[id];
        if (current.revision === snapshot.revision) {
          updateDraft(id, {
            ...current,
            status: "error",
            error: error instanceof ApiError ? error.message : undefined,
          });
        }
      }
    }

    // Send immediately when idle. Keep writes to the same question in order
    // while a request is in flight because the server uses last-write-wins.
    const previous = writes.current.get(id);
    const pending = previous ? previous.then(send) : send();
    writes.current.set(id, pending);
    void pending.then(() => {
      if (writes.current.get(id) === pending) writes.current.delete(id);
    });
  }

  function edit(id: string, draft: AnswerDraft | null) {
    if (isLocked()) return;
    const current = latest.current.drafts[id];
    updateDraft(id, {
      ...current,
      draft,
      revision: current.revision + 1,
      status: "dirty",
      error: undefined,
    });
  }

  function select(id: string, draft: AnswerDraft) {
    if (isLocked()) return;
    edit(id, draft);
    write(id);
  }

  function chooseStatement(id: string, key: string, value: boolean) {
    const draft = latest.current.drafts[id].draft;
    const statements = draft?.kind === "trueFalse" ? draft.statements : {};
    select(id, { kind: "trueFalse", statements: { ...statements, [key]: value } });
  }

  function changeText(id: string, text: string) {
    const current = latest.current.drafts[id].draft;
    if ((current?.kind === "text" ? current.text : "") !== text) {
      edit(id, text ? { kind: "text", text } : null);
    }
  }

  function clear(id: string) {
    const current = latest.current.drafts[id];
    // Clicking clear moves focus out of a short answer and may start its blur save.
    if (isLocked() || (current.status === "saving" && current.draft?.kind !== "text")) {
      return;
    }
    edit(id, null);
    write(id);
  }

  function saveDirty(id: string) {
    const current = latest.current.drafts[id];
    if (isLocked() || current.status !== "dirty") return;
    if (!current.draft && !current.saved && !writes.current.has(id)) {
      updateDraft(id, { ...current, status: "idle" });
    } else {
      write(id);
    }
  }

  function goTo(index: number) {
    const current = latest.current.index;
    if (index === current || index < 0 || index >= attempt.items.length) return;
    saveDirty(attempt.items[current].questionId);
    update({ ...latest.current, index });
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
    goTo,
    lock,
  };
}

export type AnswerWorkspace = ReturnType<typeof useAnswerDrafts>;
