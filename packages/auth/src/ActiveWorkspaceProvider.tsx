import { useEffect, useMemo, useState, type ReactNode } from "react";
import { ActiveWorkspaceContext } from "./ActiveWorkspaceContext";
import { useAuthSession } from "./AuthContext";
import type { Membership, Workspace } from "./index";

export function ActiveWorkspaceProvider({
  portal,
  children,
}: {
  portal: Workspace;
  children: ReactNode;
}) {
  const session = useAuthSession()?.session;
  const availableWorkspaces = useMemo(
    () =>
      session?.user.memberships.filter((membership) => supportsPortal(membership, portal)) ?? [],
    [portal, session],
  );
  const storageKey = session
    ? `teachmate.active-workspace.${session.user.id}.${portal.toLowerCase()}`
    : null;
  const [selectedId, setSelectedId] = useState("");

  useEffect(() => {
    if (!storageKey) {
      setSelectedId("");
      return;
    }
    const stored = window.sessionStorage.getItem(storageKey);
    setSelectedId(
      availableWorkspaces.some((membership) => membership.workspaceId === stored)
        ? (stored ?? "")
        : (availableWorkspaces[0]?.workspaceId ?? ""),
    );
  }, [availableWorkspaces, storageKey]);

  const activeWorkspace =
    availableWorkspaces.find((membership) => membership.workspaceId === selectedId) ??
    availableWorkspaces[0] ??
    null;

  function selectWorkspace(workspaceId: string) {
    if (!availableWorkspaces.some((membership) => membership.workspaceId === workspaceId)) return;
    setSelectedId(workspaceId);
    if (storageKey) window.sessionStorage.setItem(storageKey, workspaceId);
  }

  return (
    <ActiveWorkspaceContext.Provider
      value={{ activeWorkspace, availableWorkspaces, selectWorkspace }}
    >
      {children}
    </ActiveWorkspaceContext.Provider>
  );
}

function supportsPortal(membership: Membership, workspace: Workspace) {
  const portal =
    workspace === "TEACHER"
      ? "EDUCATOR"
      : workspace === "STUDENT"
        ? "STUDENT"
        : workspace === "PARENT"
          ? "PARENT"
          : "ADMIN";
  if (membership.portals?.includes(portal)) return true;
  const fallbackRoles: Record<Workspace, string[]> = {
    TEACHER: ["ORG_OWNER", "ORG_MANAGER", "TEACHER", "REVIEWER"],
    STUDENT: ["STUDENT"],
    PARENT: ["PARENT"],
    ADMIN: ["SYSTEM_ADMIN"],
  };
  return membership.roles.some((role) => fallbackRoles[workspace].includes(role));
}
