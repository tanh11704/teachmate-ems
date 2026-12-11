import { useEffect, useState } from "react";
import { ApiError } from "@teachmate/api-client";

type Resource<T> = { data?: T; error?: ApiError; loading: boolean };
const LOADING = { loading: true };
const IDLE = { loading: false };

export const asError = (error: unknown) =>
  error instanceof ApiError
    ? error
    : new ApiError(0, { detail: "Không thể kết nối. Vui lòng thử lại." });

export function useResource<T>(
  load: ((signal: AbortSignal) => Promise<T>) | null,
  key: unknown,
): Resource<T> {
  const [state, setState] = useState<{ key: unknown; load: typeof load; resource: Resource<T> }>();
  useEffect(() => {
    if (!load) return;
    const controller = new AbortController();
    void load(controller.signal).then(
      (data) => {
        if (!controller.signal.aborted) setState({ key, load, resource: { data, loading: false } });
      },
      (error) => {
        if (!controller.signal.aborted)
          setState({ key, load, resource: { error: asError(error), loading: false } });
      },
    );
    return () => controller.abort();
  }, [key, load]);
  if (!load) return IDLE;
  return state?.key === key && state?.load === load ? state.resource : LOADING;
}
