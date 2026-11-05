import { createContext, useContext } from "react";
import type { Membership } from "./index";

export type ActiveWorkspaceContextValue = {
  activeWorkspace: Membership | null;
  availableWorkspaces: Membership[];
  selectWorkspace: (workspaceId: string) => void;
};

export const ActiveWorkspaceContext = createContext<ActiveWorkspaceContextValue | null>(null);

export function useActiveWorkspace() {
  return useContext(ActiveWorkspaceContext);
}
