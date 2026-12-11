import { useEffect, useState } from "react";

export function useAttemptCountdown(monotonicDeadline: number) {
  const [seconds, setSeconds] = useState(() =>
    Math.ceil(Math.max(0, monotonicDeadline - performance.now()) / 1000),
  );

  useEffect(() => {
    let timeout: number | undefined;

    function update() {
      window.clearTimeout(timeout);
      const remaining = Math.max(0, monotonicDeadline - performance.now());
      const nextSeconds = Math.ceil(remaining / 1000);
      setSeconds(nextSeconds);
      if (remaining > 0) {
        timeout = window.setTimeout(update, remaining - (nextSeconds - 1) * 1000);
      }
    }

    timeout = window.setTimeout(update, 0);
    document.addEventListener("visibilitychange", update);
    return () => {
      window.clearTimeout(timeout);
      document.removeEventListener("visibilitychange", update);
    };
  }, [monotonicDeadline]);

  return seconds;
}
