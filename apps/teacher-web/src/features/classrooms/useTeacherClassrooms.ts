import { useEffect, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import {
  archiveClassroom,
  cloneClassroom,
  createClassroom,
  getClassroom,
  listClassrooms,
  updateClassroom,
  type Classroom,
  type CreateClassroomInput,
} from "./api";
const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function useTeacherClassrooms(session: LoginSession, tenantId: string) {
  const [classrooms, setClassrooms] = useState<Classroom[]>([]);
  const [loading, setLoading] = useState(true);
  const [creating, setCreating] = useState(false);
  const [busyClassroomId, setBusyClassroomId] = useState("");
  const [error, setError] = useState("");
  const [refresh, setRefresh] = useState(0);
  useEffect(() => {
    let active = true;
    setLoading(true);
    setError("");
    void listClassrooms(baseUrl, session, tenantId)
      .then((items) => {
        if (active) setClassrooms(items);
      })
      .catch((reason: unknown) => {
        if (active) setError(messageOf(reason));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [session, tenantId, refresh]);
  function replaceClassroom(item: Classroom) {
    setClassrooms((current) =>
      current.map((existing) => (existing.id === item.id ? item : existing)),
    );
  }
  async function create(input: CreateClassroomInput) {
    setCreating(true);
    setError("");
    try {
      const item = await createClassroom(baseUrl, session, tenantId, input);
      setClassrooms((current) => [item, ...current]);
      return true;
    } catch (reason) {
      setError(messageOf(reason));
      return false;
    } finally {
      setCreating(false);
    }
  }
  async function run(id: string, action: () => Promise<void>) {
    setBusyClassroomId(id);
    setError("");
    try {
      await action();
      return true;
    } catch (reason) {
      setError(messageOf(reason));
      return false;
    } finally {
      setBusyClassroomId("");
    }
  }
  const update = (id: string, input: CreateClassroomInput) =>
    run(id, async () =>
      replaceClassroom(await updateClassroom(baseUrl, session, tenantId, id, input)),
    );
  const archive = (item: Classroom) =>
    run(item.id, async () =>
      replaceClassroom(await archiveClassroom(baseUrl, session, tenantId, item.id)),
    );
  const clone = (item: Classroom) =>
    run(item.id, async () => {
      const copy = await cloneClassroom(baseUrl, session, tenantId, item.id);
      setClassrooms((current) => [copy, ...current]);
    });
  async function refreshOne(id: string) {
    try {
      replaceClassroom(await getClassroom(baseUrl, session, tenantId, id));
    } catch (reason) {
      setError(messageOf(reason));
    }
  }
  return {
    classrooms,
    loading,
    creating,
    busyClassroomId,
    error,
    create,
    update,
    archive,
    clone,
    refreshOne,
    reload: () => setRefresh((value) => value + 1),
  };
}
function messageOf(reason: unknown) {
  return reason instanceof Error ? reason.message : "Không thể cập nhật lớp học. Vui lòng thử lại.";
}
