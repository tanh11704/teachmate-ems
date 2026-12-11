import type { ReactNode } from "react";

export function ModerationBadge({
  children,
  tone = "neutral",
}: {
  children: ReactNode;
  tone?: "neutral" | "brand" | "danger";
}) {
  const style = {
    neutral: "bg-app text-muted",
    brand: "bg-brand-soft text-brand",
    danger: "bg-danger-soft text-danger",
  };
  return (
    <span
      className={`wrap-break-word w-fit max-w-full rounded-full px-2.5 py-1 text-xs font-semibold ${style[tone]}`}
    >
      {children}
    </span>
  );
}
