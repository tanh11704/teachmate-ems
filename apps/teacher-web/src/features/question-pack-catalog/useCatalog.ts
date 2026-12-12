import { ApiError } from "@teachmate/api-client";
import { useEffect, useState } from "react";
import { catalogApi, type CatalogPage, type PackDetail } from "./api";

type Result =
  | { kind: "catalog"; value: CatalogPage }
  | { kind: "detail"; value: PackDetail }
  | { kind: "error"; status?: number; message: string };

export function useCatalog(token: string, workspace: string, packId?: string, search = "") {
  const [attempt, setAttempt] = useState(0);
  const key = JSON.stringify([workspace, packId, search, attempt]);
  const [state, setState] = useState<{ key: string; result: Result }>();

  useEffect(() => {
    const controller = new AbortController();
    const api = catalogApi(token, workspace);
    async function load() {
      try {
        const result: Result = packId
          ? { kind: "detail", value: await api.detail(packId, controller.signal) }
          : {
              kind: "catalog",
              value: await api.list(new URLSearchParams(search), controller.signal),
            };
        if (!controller.signal.aborted) setState({ key, result });
      } catch (error) {
        if (controller.signal.aborted) return;
        setState({
          key,
          result: {
            kind: "error",
            status: error instanceof ApiError ? error.status : undefined,
            message: error instanceof ApiError ? error.message : "Không thể tải gói câu hỏi.",
          },
        });
      }
    }
    void load();
    return () => controller.abort();
  }, [key, token, workspace, packId, search]);

  return {
    result: state?.key === key ? state.result : undefined,
    reload: () => setAttempt((value) => value + 1),
  };
}
