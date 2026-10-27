import { useEffect, useState, type SyntheticEvent } from "react";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import {
  listMembers,
  listMemberHistory,
  changeMemberRole,
  changeMemberStatus,
  type InvitationRole,
  type OrganizationMember,
  type MembershipChange,
} from "./api";
import { messageOf } from "./presentation";
const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export type MemberAction = { member: OrganizationMember; kind: "role" | "status" | "history" };

export function useMemberDirectory(session: LoginSession, workspaceId: string) {
  const [members, setMembers] = useState<OrganizationMember[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [action, setAction] = useState<MemberAction | null>(null);
  useEffect(() => {
    let active = true;
    setMembers([]);
    setError("");
    setLoading(true);
    setAction(null);
    void listMembers(apiBaseUrl, session, workspaceId)
      .then((items) => {
        if (active) setMembers(items);
      })
      .catch((reason: unknown) => {
        if (active)
          setError(
            reason instanceof ApiError && reason.status === 403
              ? "Bạn không có quyền xem thành viên trong tổ chức này."
              : messageOf(reason),
          );
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [session, workspaceId]);
  return { members, setMembers, loading, error, action, setAction };
}

export function useMemberAction(
  action: MemberAction,
  roles: InvitationRole[],
  session: LoginSession,
  workspaceId: string,
  onSaved: (member: OrganizationMember) => void,
) {
  const [history, setHistory] = useState<MembershipChange[]>([]);
  const [loading, setLoading] = useState(action.kind === "history");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [reason, setReason] = useState("");
  const [role, setRole] = useState<InvitationRole>(
    roles.find((item) => item !== action.member.role) ?? "TEACHER",
  );
  const suspend = action.member.status === "ACTIVE";
  useEffect(() => {
    if (action.kind !== "history") return;
    let active = true;
    void listMemberHistory(apiBaseUrl, session, workspaceId, action.member.membershipId)
      .then((items) => {
        if (active) setHistory(items);
      })
      .catch((reason: unknown) => {
        if (active) setError(messageOf(reason));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [action, session, workspaceId]);
  async function submit(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!reason.trim()) {
      setError("Vui lòng nhập lý do thay đổi.");
      return;
    }
    setSaving(true);
    setError("");
    try {
      const saved =
        action.kind === "role"
          ? await changeMemberRole(
              apiBaseUrl,
              session,
              workspaceId,
              action.member.membershipId,
              role,
              reason.trim(),
            )
          : await changeMemberStatus(
              apiBaseUrl,
              session,
              workspaceId,
              action.member.membershipId,
              suspend ? "SUSPENDED" : "ACTIVE",
              reason.trim(),
            );
      onSaved(saved);
    } catch (reason) {
      setError(messageOf(reason));
    } finally {
      setSaving(false);
    }
  }
  return { history, loading, saving, error, reason, setReason, role, setRole, suspend, submit };
}
