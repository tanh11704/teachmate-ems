import { motion, type Transition } from "framer-motion";

export const snappySpring: Transition = { type: "spring", stiffness: 520, damping: 42, mass: 0.8 };
export const panelTransition: Transition = { duration: 0.2, ease: [0.2, 0, 0, 1] };

/**
 * Highlight that slides between the active items of a nav/tablist sharing the same `layoutId`.
 * The parent must be `relative isolate` so the indicator sits behind its label.
 */
export function ActiveIndicator({
  layoutId,
  className = "bg-brand-soft rounded-[inherit]",
}: {
  layoutId: string;
  className?: string;
}) {
  return (
    <motion.span
      aria-hidden="true"
      className={`absolute inset-0 -z-10 ${className}`}
      layoutId={layoutId}
      transition={snappySpring}
    />
  );
}
