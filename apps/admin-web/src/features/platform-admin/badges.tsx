import type { ReactNode } from "react";
import type { WorkspaceType } from "./api";
import { statusTone, workspaceTypeNames } from "./presentation";

export function StatusBadge({ status, children }: { status: string; children: ReactNode }) {
  return (
    <span
      className={`inline-flex shrink-0 items-center gap-1.5 whitespace-nowrap rounded-full px-2.5 py-1 text-xs font-semibold ${statusTone(status)}`}
    >
      <span aria-hidden="true" className="size-1.5 rounded-full bg-current" />
      {children}
    </span>
  );
}

export function TypeBadge({ type }: { type: WorkspaceType }) {
  return (
    <span className="bg-brand-soft text-brand inline-flex shrink-0 whitespace-nowrap rounded-full px-2.5 py-1 text-xs font-semibold">
      {workspaceTypeNames[type]}
    </span>
  );
}
