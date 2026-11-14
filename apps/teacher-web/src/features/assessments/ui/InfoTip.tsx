import { useId, useState, type ReactNode } from "react";
import { IconInfo } from "./icons";

/**
 * Small "ⓘ" trigger that reveals an explanation on hover, keyboard focus or tap,
 * so long helper sentences stay out of the main reading flow.
 */
export function InfoTip({
  children,
  label = "Giải thích",
  align = "start",
}: {
  children: ReactNode;
  label?: string;
  align?: "start" | "end";
}) {
  const id = useId();
  const [open, setOpen] = useState(false);
  return (
    <span
      className="info-tip"
      onMouseEnter={() => setOpen(true)}
      onMouseLeave={() => setOpen(false)}
    >
      <button
        type="button"
        className="info-tip-trigger help-indicator"
        aria-label={label}
        aria-describedby={id}
        onClick={() => setOpen(true)}
        onFocus={() => setOpen(true)}
        onBlur={() => setOpen(false)}
        onKeyDown={(event) => {
          if (event.key === "Escape") setOpen(false);
        }}
      >
        <IconInfo className="size-3.5" />
      </button>
      <span
        role="tooltip"
        id={id}
        className="info-tip-bubble"
        data-align={align}
        data-open={open ? "" : undefined}
      >
        {children}
      </span>
    </span>
  );
}
