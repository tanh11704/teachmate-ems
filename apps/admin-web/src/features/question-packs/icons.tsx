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
export const IconInbox = (props: Props) => (
  <Icon {...props}>
    <path d="M4 5h16l2 9v5H2v-5l2-9Zm-2 9h6l2 2h4l2-2h6" />
  </Icon>
);
export const IconShieldCheck = (props: Props) => (
  <Icon {...props}>
    <path d="M12 22s8-4 8-11V5l-8-3-8 3v6c0 7 8 11 8 11Zm-3-10 2 2 4-4" />
  </Icon>
);
export const IconTag = (props: Props) => (
  <Icon {...props}>
    <path d="M3 3h8l10 10-8 8L3 11V3Zm5 5h.01" />
  </Icon>
);
export const IconHistory = (props: Props) => (
  <Icon {...props}>
    <path d="M3 12a9 9 0 1 1 2.6 6.4M3 6v6h6m3-5v5l3 2" />
  </Icon>
);
export const IconEyeOff = (props: Props) => (
  <Icon {...props}>
    <path d="m3 3 18 18M10 10a3 3 0 0 0 4 4M2 12s4-6 10-6c5.5 0 10 6 10 6s-1 1.5-2.5 3M16 17.5c-6.4 2.9-12-2.1-14-5.5" />
  </Icon>
);
export const IconSend = (props: Props) => (
  <Icon {...props}>
    <path d="m22 2-7 20-4-9-9-4 20-7ZM11 13 22 2" />
  </Icon>
);
