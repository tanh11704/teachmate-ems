import { useEffect, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import {
  inviteCollaborator,
  listCollaborators,
  revokeCollaborator,
  type ClassroomCollaborator,
  type ClassroomCollaboratorList,
  type CollaboratorRole,
} from "./api";
const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export type InviteFailure = { message: string; field: "email" | "role" | null };

export function useClassroomCollaborators(
  session: LoginSession,
  tenantId: string,
  classroomId: string,
) {
  const [data, setData] = useState<ClassroomCollaboratorList | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [refresh, setRefresh] = useState(0);
  const [inviting, setInviting] = useState(false);
  const [inviteError, setInviteError] = useState<InviteFailure | null>(null);
  const [busyId, setBusyId] = useState("");
  const [actionError, setActionError] = useState("");
  useEffect(() => {
    let active = true;
    setLoading(true);
    setError("");
    void listCollaborators(apiBaseUrl, session, tenantId, classroomId)
      .then((value) => {
        if (active) setData(value);
      })
      .catch((reason: unknown) => {
        if (active) setError(messageOf(reason, "Không thể tải danh sách giáo viên cộng tác."));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [session, tenantId, classroomId, refresh]);

  async function invite(email: string, role: CollaboratorRole) {
    setInviting(true);
    setInviteError(null);
    try {
      const created = await inviteCollaborator(apiBaseUrl, session, tenantId, classroomId, {
        email,
        role,
      });
      setData((current) =>
        current ? { ...current, items: [...current.items, created] } : current,
      );
      return created;
    } catch (reason) {
      setInviteError(inviteFailure(reason));
      return null;
    } finally {
      setInviting(false);
    }
  }

  async function revoke(row: ClassroomCollaborator) {
    setBusyId(row.id);
    setActionError("");
    try {
      await revokeCollaborator(apiBaseUrl, session, tenantId, classroomId, row.id);
      setData((current) =>
        current ? { ...current, items: current.items.filter((item) => item.id !== row.id) } : null,
      );
      return true;
    } catch (reason) {
      setActionError(messageOf(reason, "Không thể thu hồi quyền. Vui lòng thử lại."));
      return false;
    } finally {
      setBusyId("");
    }
  }

  return {
    data,
    loading,
    error,
    inviting,
    inviteError,
    clearInviteError: () => setInviteError(null),
    busyId,
    actionError,
    invite,
    revoke,
    reload: () => setRefresh((value) => value + 1),
  };
}

function inviteFailure(reason: unknown): InviteFailure {
  const message = messageOf(reason, "Không thể gửi lời mời. Vui lòng thử lại.");
  if (reason instanceof ApiError && reason.status === 422) {
    const fieldError = reason.fieldErrors[0];
    const field = fieldError?.field?.replace(/^\//, "");
    return {
      // Business 422s carry the specific Vietnamese reason in detail; bean validation in the field.
      message:
        reason.code === "VALIDATION_ERROR" && fieldError?.message ? fieldError.message : message,
      field: field === "role" ? "role" : "email",
    };
  }
  return { message, field: null };
}

function messageOf(reason: unknown, fallback: string) {
  return reason instanceof Error && reason.message ? reason.message : fallback;
}
