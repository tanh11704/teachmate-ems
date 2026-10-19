import { useEffect, useState } from "react";

export function useExpiredAt(value?: string | null) {
  const [now, setNow] = useState(Date.now);
  useEffect(() => {
    let timer: ReturnType<typeof setTimeout> | undefined;
    function check() {
      const time = Date.now();
      setNow(time);
      const remaining = value ? Date.parse(value) - time : 0;
      if (remaining > 0) timer = setTimeout(check, Math.min(remaining, 2_147_483_647));
    }
    check();
    return () => clearTimeout(timer);
  }, [value]);
  return Boolean(value && Date.parse(value) <= now);
}
