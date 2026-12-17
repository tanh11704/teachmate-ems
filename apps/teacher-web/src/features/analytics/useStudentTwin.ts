import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { useEffect, useEffectEvent, useMemo, useState } from "react";
import { studentTwinApi, type StudentTwin } from "./api";

type Settled = { kind: "ready"; data: StudentTwin } | { kind: "forbidden" | "notFound" | "error" };

export function useStudentTwin(
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  enrollmentId: string,
) {
  const [revision, setRevision] = useState(0);
  const key = `${tenantId}:${classroomId}:${enrollmentId}:${session.user.id}`;
  const request = useMemo(() => ({ key, revision }), [key, revision]);
  const [settled, setSettled] = useState<{ request: typeof request; result: Settled }>();
  const read = useEffectEvent((signal: AbortSignal) =>
    studentTwinApi(session, tenantId).getStudentTwin(classroomId, enrollmentId, signal),
  );

  useEffect(() => {
    const controller = new AbortController();
    const finish = (result: Settled) => {
      if (!controller.signal.aborted) setSettled({ request, result });
    };
    void read(AbortSignal.any([controller.signal, AbortSignal.timeout(10_000)])).then(
      (data) => finish({ kind: "ready", data }),
      (error: unknown) => {
        const status = error instanceof ApiError ? error.status : null;
        finish({ kind: status === 403 ? "forbidden" : status === 404 ? "notFound" : "error" });
      },
    );
    return () => controller.abort();
  }, [request]);

  return {
    state: settled?.request === request ? settled.result : { kind: "loading" as const },
    reload: () => setRevision((current) => current + 1),
  };
}
