import { useEffect, useMemo, useRef, useState, type SyntheticEvent } from "react";
import { ApiError } from "@teachmate/api-client";
import { useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { createRequestId } from "../../shared/createRequestId";
import { assessmentAccess } from "./access";
import {
  assessmentApi,
  fromVietnamTime,
  type Assessment,
  type AssessmentType,
  type AssessmentPolicy,
  type PolicyPreview,
  type PolicyWarning,
  type RepetitionMode,
} from "./api";

import { typeDefaults } from "./policyPresets";

const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function useAssessmentPolicies(initialAssessmentId: string | null = null) {
  const session = useAuthSession()?.session;
  const workspaceId = useActiveWorkspace()?.activeWorkspace?.workspaceId;
  const api = useMemo(
    () => (session && workspaceId ? assessmentApi(baseUrl, session, workspaceId) : null),
    [session, workspaceId],
  );
  const { canRead, canManage } = assessmentAccess(session, workspaceId);
  const [items, setItems] = useState<Assessment[]>([]);
  const [selected, setSelected] = useState<Assessment | null>(null);
  const [selectedType, setSelectedType] = useState<AssessmentType>("QUIZ");
  const [unlimitedDuration, setUnlimitedDuration] = useState(false);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [preview, setPreview] = useState<PolicyPreview | null>(null);
  const [notice, setNotice] = useState("");
  const [warnings, setWarnings] = useState<PolicyWarning[]>([]);
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  // Preserve a draft ID across retries, including an ambiguous network failure.
  const [draftId, setDraftId] = useState(() => createRequestId());
  const initialSelection = useRef(!initialAssessmentId);
  useEffect(() => {
    let active = true;
    if (api && canRead)
      void api
        .list()
        .then(async (page) => {
          if (!active) return;
          setItems(page.items);
          setNextCursor(page.nextCursor);
          if (!initialSelection.current && initialAssessmentId) {
            const assessment =
              page.items.find((item) => item.id === initialAssessmentId) ??
              (await api.get(initialAssessmentId));
            if (!active) return;
            initialSelection.current = true;
            setSelected(assessment);
            setSelectedType(assessment.type);
            setUnlimitedDuration(assessment.policySnapshot.policy.durationSeconds === 0);
            if (!page.items.some((item) => item.id === assessment.id))
              setItems([assessment, ...page.items]);
          }
        })
        .catch((reason) => {
          if (active) setError(messageOf(reason));
        })
        .finally(() => {
          if (active) setLoading(false);
        });
    return () => {
      active = false;
    };
  }, [api, canRead, initialAssessmentId]);

  async function submit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    if (!api || !canManage) return;
    const form = new FormData(event.currentTarget);
    const optionalNumber = (name: string) => {
      const value = form.get(name);
      return value === null || value === "" ? null : Number(value);
    };
    const mode = String(form.get("repetitionMode") ?? "ALLOW_REPEAT") as RepetitionMode;
    const policy: AssessmentPolicy = {
      repetition: {
        mode,
        unseenPercent: mode === "MIXED" ? optionalNumber("unseenPercent") : null,
        minReuseIntervalDays:
          mode === "UNSEEN_ONLY" ? null : optionalNumber("minReuseIntervalDays"),
        maxExposuresPerStudent:
          mode === "UNSEEN_ONLY" ? null : optionalNumber("maxExposuresPerStudent"),
      },
      durationSeconds: unlimitedDuration ? 0 : Number(form.get("durationSeconds")),
      maxAttempts: Number(form.get("maxAttempts")),
      feedbackReleaseMode: String(
        form.get("feedbackReleaseMode"),
      ) as AssessmentPolicy["feedbackReleaseMode"],
      feedbackDetailLevel: String(
        form.get("feedbackDetailLevel"),
      ) as AssessmentPolicy["feedbackDetailLevel"],
      shuffleQuestions: form.has("shuffleQuestions"),
      shuffleAnswers: form.has("shuffleAnswers"),
      opensAt: fromVietnamTime(String(form.get("opensAt"))),
      closesAt: fromVietnamTime(String(form.get("closesAt"))),
      reconnectGraceSeconds: Number(form.get("reconnectGraceSeconds")),
    };
    setError("");
    setFieldErrors({});
    setNotice("");
    setWarnings([]);
    setPreview(null);
    const repetition = policy.repetition!;
    const repetitionErrors: Record<string, string> = {};
    if (
      mode === "MIXED" &&
      (repetition.unseenPercent === null ||
        !Number.isInteger(repetition.unseenPercent) ||
        repetition.unseenPercent < 1 ||
        repetition.unseenPercent > 99)
    )
      repetitionErrors.unseenPercent = "Tỷ lệ câu chưa gặp phải từ 1 đến 99%.";
    for (const [name, value, min, max] of [
      ["minReuseIntervalDays", repetition.minReuseIntervalDays, 0, 365],
      ["maxExposuresPerStudent", repetition.maxExposuresPerStudent, 1, 100],
    ] as const) {
      if (value !== null && (!Number.isInteger(value) || value < min || value > max))
        repetitionErrors[name] = `Giá trị phải là số nguyên từ ${min} đến ${max}.`;
    }
    if (Object.keys(repetitionErrors).length) {
      setFieldErrors(repetitionErrors);
      return;
    }
    if (policy.closesAt <= policy.opensAt) {
      setFieldErrors({ closesAt: "Giờ kết thúc phải sau giờ bắt đầu." });
      return;
    }
    setBusy(true);
    try {
      if (event.nativeEvent.submitter?.getAttribute("value") === "preview") {
        setPreview(await api.preview(policy));
      } else {
        const { warnings: savedWarnings, ...saved } = await api.configure(
          selected?.id ?? draftId,
          String(form.get("title")),
          String(form.get("type")) as AssessmentType,
          selected?.policySnapshot.version ?? 0,
          policy,
        );
        setWarnings(savedWarnings);
        setItems((current) => [saved, ...current.filter((item) => item.id !== saved.id)]);
        setSelected(saved);
        setNotice(`Đã lưu phiên bản cấu hình ${saved.policySnapshot.version}.`);
      }
    } catch (reason) {
      setError(messageOf(reason));
      if (reason instanceof ApiError)
        setFieldErrors(
          Object.fromEntries(
            reason.fieldErrors.map((e) => [e.field.split("/").at(-1) ?? "", e.message]),
          ),
        );
    } finally {
      setBusy(false);
    }
  }
  async function refreshSelected() {
    if (!api || !selected) return;
    const saved = await api.get(selected.id);
    setSelected((current) => (current?.id === saved.id ? saved : current));
    setItems((current) => current.map((item) => (item.id === saved.id ? saved : item)));
  }
  async function loadMore() {
    if (!api || !canRead || !nextCursor) return;
    setBusy(true);
    try {
      const page = await api.list(nextCursor);
      setItems((current) => [
        ...current,
        ...page.items.filter((item) => !current.some((known) => known.id === item.id)),
      ]);
      setNextCursor(page.nextCursor);
    } catch (reason) {
      setError(messageOf(reason));
    } finally {
      setBusy(false);
    }
  }

  function selectAssessment(id: string) {
    const assessment = items.find((item) => item.id === id) ?? null;
    setSelected(assessment);
    setSelectedType(assessment?.type ?? "QUIZ");
    setUnlimitedDuration(
      (assessment?.policySnapshot.policy.durationSeconds ?? typeDefaults.QUIZ.durationSeconds) ===
        0,
    );
    clearMessages();
    setFieldErrors({});
    setDraftId(createRequestId());
  }

  function changeType(type: AssessmentType) {
    setSelectedType(type);
    if (!selected) setUnlimitedDuration(typeDefaults[type].durationSeconds === 0);
    clearMessages();
    setFieldErrors({});
  }

  function clearMessages() {
    setPreview(null);
    setNotice("");
    setWarnings([]);
  }

  return {
    refreshSelected,
    canRead,
    canManage,
    items,
    selected,
    selectedType,
    changeType,
    unlimitedDuration,
    setUnlimitedDuration,
    loading,
    busy,
    error,
    preview,
    notice,
    warnings,
    fieldErrors,
    hasMore: nextCursor !== null,
    loadMore,
    submit,
    selectAssessment,
    clearMessages,
  };
}

function messageOf(reason: unknown) {
  return reason instanceof Error ? reason.message : "Không thể tải cấu hình. Vui lòng thử lại.";
}
