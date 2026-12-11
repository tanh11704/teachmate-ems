import type { ReactNode } from "react";

function Icon({ children, color = "text-brand" }: { children: ReactNode; color?: string }) {
  return (
    <svg
      aria-hidden="true"
      className={`${color} h-5 w-5 shrink-0`}
      fill="none"
      viewBox="0 0 24 24"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      {children}
    </svg>
  );
}

export function ClipboardIcon({ color }: { color?: string }) {
  return (
    <Icon color={color}>
      <path d="M8 4H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2h-2" />
      <rect x="8" y="2" width="8" height="5" rx="2" />
      <path d="m8 14 3 3 5-5" />
    </Icon>
  );
}

export function CalendarIcon() {
  return (
    <Icon>
      <rect x="3" y="5" width="18" height="16" rx="2" />
      <path d="M16 3v4M8 3v4M3 10h18m-13 5h2m4 0h2" />
    </Icon>
  );
}

export function TimerIcon() {
  return (
    <Icon>
      <circle cx="12" cy="14" r="8" />
      <path d="M10 2h4m-2 0v4m5.5 2.5L19 7m-7 3v4l2.5 1.5" />
    </Icon>
  );
}

export function RepeatIcon() {
  return (
    <Icon>
      <path d="m17 2 4 4-4 4m4-4H7a4 4 0 0 0-4 4v1m4 11-4-4 4-4m-4 4h14a4 4 0 0 0 4-4v-1" />
    </Icon>
  );
}

export function PlayIcon() {
  return (
    <Icon color="text-current">
      <path d="m9 5 11 7-11 7z" />
    </Icon>
  );
}

export function ClassIcon() {
  return (
    <Icon>
      <rect x="3" y="3" width="18" height="13" rx="2" />
      <path d="M8 21l4-5 4 5M8 8h8m-8 4h5" />
    </Icon>
  );
}

export function EmptyIcon() {
  return (
    <Icon>
      <path d="M3 13l3-8h12l3 8v5a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zm0 0h5l2 3h4l2-3h5" />
    </Icon>
  );
}
