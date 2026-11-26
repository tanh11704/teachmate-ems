import { collaboratorBadges, type BadgeKind } from "./collaboratorLabels";

export function CollaboratorRoleBadge({ role }: { role: BadgeKind | undefined | null }) {
  if (!role) return null;
  const badge = collaboratorBadges[role];
  return (
    <span
      className={`inline-flex shrink-0 items-center rounded-full px-2.5 py-0.5 text-xs font-semibold ${badge.className}`}
    >
      {badge.label}
    </span>
  );
}
