import { useEffect, useRef, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import {
  createStudentGroup,
  listStudentGroups,
  renameStudentGroup,
  type StudentGroup,
  type StudentGroupSummary,
} from "./api";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export const GROUP_NAME_MAX = 100;

/** Mirrors the backend rule: trim, NFC, 1–100 code points, no control characters. */
export function normalizeGroupName(raw: string): { name: string; error: string | null } {
  const name = raw.trim().normalize("NFC");
  const length = [...name].length;
  if (!length || length > GROUP_NAME_MAX || /\p{Cc}/u.test(name))
    return { name, error: "Tên nhóm phải có từ 1 đến 100 ký tự." };
  return { name, error: null };
}

export function errorMessage(reason: unknown, fallback: string) {
  return reason instanceof Error && reason.message ? reason.message : fallback;
}

export type GroupActionResult = { ok: true; group: StudentGroup } | { ok: false; error: string };

export function useStudentGroups(session: LoginSession, tenantId: string, classroomId: string) {
  const [groups, setGroups] = useState<StudentGroupSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [creating, setCreating] = useState(false);
  const [renamingId, setRenamingId] = useState("");
  const [version, setVersion] = useState(0);
  const busy = useRef(false);

  useEffect(() => {
    let active = true;
    const controller = new AbortController();
    setLoading(true);
    setError("");
    void listStudentGroups(apiBaseUrl, session, tenantId, classroomId, controller.signal)
      .then((items) => {
        if (active) setGroups(items);
      })
      .catch((reason: unknown) => {
        if (active) setError(errorMessage(reason, "Không thể tải danh sách nhóm."));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
      controller.abort();
    };
  }, [session, tenantId, classroomId, version]);

  async function run(
    raw: string,
    pending: (value: boolean) => void,
    send: (name: string) => Promise<StudentGroup>,
  ): Promise<GroupActionResult> {
    const { name, error: invalid } = normalizeGroupName(raw);
    if (invalid) return { ok: false, error: invalid };
    if (busy.current) return { ok: false, error: "Đang xử lý yêu cầu trước, vui lòng chờ." };
    busy.current = true;
    pending(true);
    try {
      const group = await send(name);
      setVersion((value) => value + 1);
      return { ok: true, group };
    } catch (reason) {
      return { ok: false, error: errorMessage(reason, "Không thể lưu nhóm.") };
    } finally {
      busy.current = false;
      pending(false);
    }
  }

  return {
    groups,
    loading,
    error,
    creating,
    renamingId,
    refresh: () => setVersion((value) => value + 1),
    create: (raw: string) =>
      run(raw, setCreating, (name) =>
        createStudentGroup(apiBaseUrl, session, tenantId, classroomId, name),
      ),
    rename: (groupId: string, raw: string) =>
      run(
        raw,
        (value) => setRenamingId(value ? groupId : ""),
        (name) => renameStudentGroup(apiBaseUrl, session, tenantId, classroomId, groupId, name),
      ),
  };
}
