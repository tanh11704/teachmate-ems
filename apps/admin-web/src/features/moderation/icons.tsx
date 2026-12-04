import type { ReactNode } from "react";

function Icon({ children, className = "size-4" }: { children: ReactNode; className?: string }) {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.7"
      strokeLinecap="round"
      strokeLinejoin="round"
      className={`shrink-0 ${className}`}
    >
      {children}
    </svg>
  );
}
type Props = { className?: string };
export function IconFlag(props: Props) {
  return (
    <Icon {...props}>
      <path d="M5 21V4m0 1c5-5 9 4 14 0v11c-5 4-9-5-14 0" />
    </Icon>
  );
}
export function IconShield(props: Props) {
  return (
    <Icon {...props}>
      <path d="m12 22 4-3c3-2 4-4 4-8V5l-8-3-8 3v6c0 4 1 6 4 8l4 3Z" />
      <path d="m8.5 12 2.5 2.5 4.5-5" />
    </Icon>
  );
}
export function IconEyeOff(props: Props) {
  return (
    <Icon {...props}>
      <path d="m3 3 18 18M10 10a3 3 0 0 0 4 4M2 12s4-6 10-6c5.5 0 10 6 10 6s-1 1.5-2.5 3M16 17.5c-6.4 2.9-12-2.1-14-5.5" />
    </Icon>
  );
}
export function IconLock(props: Props) {
  return (
    <Icon {...props}>
      <rect x="5" y="10" width="14" height="11" rx="2" />
      <path d="M8 10V6a4 4 0 0 1 8 0v4m-4 4v3" />
    </Icon>
  );
}
export function IconAlert(props: Props) {
  return (
    <Icon {...props}>
      <path d="m12 3 10 17H2L12 3Zm0 6v4m0 3h.01" />
    </Icon>
  );
}
export function IconSpinner(props: Props) {
  return (
    <Icon className={`motion-safe:animate-spin ${props.className ?? "size-4"}`}>
      <path d="M21 12a9 9 0 1 1-9-9" />
    </Icon>
  );
}
export function IconHistory(props: Props) {
  return (
    <Icon {...props}>
      <path d="M3 12a9 9 0 1 1 2 5.6M3 4v8h7m2-5v5l3 2" />
    </Icon>
  );
}
