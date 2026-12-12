import { useEffect, useMemo, useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import { hasPermission } from "@teachmate/auth";
import { useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { createRequestId } from "../../shared/createRequestId";
import {
  assessmentApi,
  type AssessmentBlueprint,
  type BlueprintCell,
  type AssessmentStatus,
  type GenerateAssessmentRequest,
} from "./api";
import { assessmentAccess } from "./access";
import { validateCells } from "./blueprint";
const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function useAssessmentBlueprint(
  assessmentId: string,
  status: AssessmentStatus,
  onApplied: () => void,
  itemsRevision = 0,
) {
  const session = useAuthSession()?.session;
  const workspaceId = useActiveWorkspace()?.activeWorkspace?.workspaceId;
  const api = useMemo(
    () => (session && workspaceId ? assessmentApi(baseUrl, session, workspaceId) : null),
    [session, workspaceId],
  );
  const canManage =
    ["DRAFT", "PUBLISHED"].includes(status) && assessmentAccess(session, workspaceId).canManage;
  const canReadContent = Boolean(
    session && workspaceId && hasPermission(session, "CONTENT_READ", workspaceId),
  );
  const [server, setServer] = useState<AssessmentBlueprint | null>(null);
  const [cells, setCells] = useState<BlueprintCell[]>([]);
  const [points, setPoints] = useState(1);
  const [itemCount, setItemCount] = useState(0);
  const [seed, setSeedValue] = useState("");
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState<"save" | "generate" | null>(null);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [conflict, setConflict] = useState(false);
  const [rowErrors, setRowErrors] = useState<Record<number, string>>({});
  const [reloadKey, setReloadKey] = useState(0);
  const generation = useRef(0);
  const generationId = useRef(createRequestId());
  const pendingGeneration = useRef<{ id: string; body: GenerateAssessmentRequest } | null>(null);
  useEffect(() => {
    let active = true;
    generation.current++;
    generationId.current = createRequestId();
    pendingGeneration.current = null;
    setServer(null);
    setCells([]);
    setPoints(1);
    setSeedValue("");
    setError("");
    setNotice("");
    setConflict(false);
    setBusy(null);
    setRowErrors({});
    setLoading(true);
    if (api)
      void api
        .blueprint(assessmentId)
        .then((value) => {
          if (active) {
            setServer(value);
            setCells(value.cells);
            setPoints(value.pointsPerItem);
          }
        })
        .catch((reason) => {
          if (active) setError(messageOf(reason));
        })
        .finally(() => {
          if (active) setLoading(false);
        });
    else setLoading(false);
    return () => {
      active = false;
      generation.current++;
    };
  }, [api, assessmentId, reloadKey]);
  useEffect(() => {
    let active = true;
    setItemCount(0);
    if (api)
      void api
        .items(assessmentId)
        .then((value) => {
          if (!active) return;
          setItemCount(value.itemCount);
          setServer((previous) =>
            previous ? { ...previous, itemsVersion: value.itemsVersion } : previous,
          );
        })
        .catch(() => {
          /* Blueprint version still guards a stale item list on the server. */
        });
    return () => {
      active = false;
    };
  }, [api, assessmentId, itemsRevision]);
  const dirty = Boolean(
    server &&
    (points !== server.pointsPerItem ||
      JSON.stringify(payload(cells)) !== JSON.stringify(payload(server.cells))),
  );
  const canGenerate =
    canManage && canReadContent && !dirty && Boolean(server && server.blueprintVersion > 0);
  function update(next: BlueprintCell[]) {
    if (!canManage || busy || loading) return;
    setCells(next);
    setRowErrors({});
    setNotice("");
    generationId.current = createRequestId();
    pendingGeneration.current = null;
  }
  function changePoints(value: number) {
    if (canManage && !busy) {
      setPoints(value);
      generationId.current = createRequestId();
      pendingGeneration.current = null;
    }
  }
  function setSeed(value: string) {
    if (!busy) {
      setSeedValue(value);
      generationId.current = createRequestId();
      pendingGeneration.current = null;
    }
  }
  function failed(reason: unknown) {
    setError(messageOf(reason));
    if (reason instanceof ApiError) {
      setConflict(reason.status === 409);
      setRowErrors(
        Object.fromEntries(
          reason.fieldErrors.flatMap((e) => {
            const match = /^\/cells\/(\d+)\/(conceptId|cognitiveLevel|questionCount)$/.exec(
              e.field,
            );
            return match ? [[Number(match[1]), e.message]] : [];
          }),
        ),
      );
    }
  }
  async function save() {
    if (!api || !server || !canManage || busy) return;
    const errors = validateCells(cells);
    setRowErrors(errors);
    if (Object.keys(errors).length) {
      setError(Object.values(errors)[0]);
      return;
    }
    if (
      !Number.isFinite(points) ||
      points < 0.01 ||
      points > 100 ||
      !Number.isInteger(Math.round(points * 10000) / 100)
    ) {
      setError("Điểm mỗi câu phải từ 0,01 đến 100 và tối đa 2 chữ số thập phân.");
      return;
    }
    const current = generation.current;
    setBusy("save");
    setError("");
    setNotice("");
    try {
      const value = await api.saveBlueprint(
        assessmentId,
        server.blueprintVersion,
        points,
        payload(cells),
      );
      if (current !== generation.current) return;
      setServer(value);
      setCells(value.cells);
      setPoints(value.pointsPerItem);
      setConflict(false);
      setNotice("Đã lưu ma trận.");
      generationId.current = createRequestId();
      pendingGeneration.current = null;
    } catch (reason) {
      if (current === generation.current) failed(reason);
    } finally {
      if (current === generation.current) setBusy(null);
    }
  }
  async function generate() {
    if (!api || !server || !canGenerate || busy) return;
    const numericSeed = seed.trim() === "" ? null : Number(seed);
    if (numericSeed !== null && (!Number.isSafeInteger(numericSeed) || numericSeed < 0)) {
      setError("Seed phải là số nguyên từ 0 đến 9007199254740991.");
      return;
    }
    const current = generation.current;
    setBusy("generate");
    setError("");
    setNotice("");
    try {
      const request = pendingGeneration.current ?? {
        id: generationId.current,
        body: {
          blueprintVersion: server.blueprintVersion,
          expectedItemsVersion: server.itemsVersion,
          seed: numericSeed,
        },
      };
      pendingGeneration.current = request;
      const value = await api.generate(assessmentId, request.id, request.body);
      if (current !== generation.current) return;
      generationId.current = createRequestId();
      pendingGeneration.current = null;
      setServer({
        ...server,
        latestGeneration: value,
        itemsVersion: value.resultItemsVersion ?? server.itemsVersion,
      });
      setConflict(false);
      if (value.status === "APPLIED") onApplied();
    } catch (reason) {
      if (current !== generation.current) return;
      if (reason instanceof ApiError && reason.status >= 400 && reason.status < 500) {
        generationId.current = createRequestId();
        pendingGeneration.current = null;
      }
      failed(reason);
    } finally {
      if (current === generation.current) setBusy(null);
    }
  }
  return {
    session,
    workspaceId,
    itemCount,
    server,
    cells,
    points,
    seed,
    loading,
    busy,
    error,
    notice,
    conflict,
    rowErrors,
    dirty,
    canManage,
    canGenerate,
    canReadContent,
    update,
    changePoints,
    setSeed,
    save,
    generate,
    reload: () => setReloadKey((value) => value + 1),
    reset: () => {
      if (server && !busy) {
        update(server.cells);
        setPoints(server.pointsPerItem);
        setError("");
        setConflict(false);
      }
    },
  };
}
function payload(cells: BlueprintCell[]) {
  return cells.map(({ conceptId, cognitiveLevel, questionCount }) => ({
    conceptId,
    cognitiveLevel,
    questionCount,
  }));
}
function messageOf(reason: unknown) {
  // Plan errors carry a specific, safe Vietnamese message from the server (TM-106).
  if (reason instanceof ApiError && reason.code === "PLAN_FEATURE_NOT_INCLUDED")
    return reason.message;
  if (reason instanceof ApiError && reason.status === 403)
    return "Bạn không có quyền thao tác ma trận hoặc xem ngân hàng câu hỏi.";
  return reason instanceof Error ? reason.message : "Không thể tải ma trận. Vui lòng thử lại.";
}
