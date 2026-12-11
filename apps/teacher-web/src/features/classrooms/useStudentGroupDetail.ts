import { useEffect, useMemo, useRef, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import {
  addStudentGroupMembers,
  getStudentGroup,
  listClassroomEnrollments,
  removeStudentGroupMember,
  type ClassroomStudent,
  type StudentGroup,
  type StudentGroupMember,
} from "./api";
import { errorMessage } from "./useStudentGroups";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
const CANDIDATE_PAGE_SIZE = 100;

export function useStudentGroupDetail(
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  groupId: string,
  loadCandidates: boolean,
  onChanged?: () => void,
) {
  const [group, setGroup] = useState<StudentGroup | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [version, setVersion] = useState(0);
  const [adding, setAdding] = useState(false);
  const [removingId, setRemovingId] = useState("");
  const busy = useRef(false);

  const [roster, setRoster] = useState<ClassroomStudent[]>([]);
  const [rosterPage, setRosterPage] = useState(0);
  const [rosterVersion, setRosterVersion] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [candidatesLoading, setCandidatesLoading] = useState(loadCandidates);
  const [candidatesError, setCandidatesError] = useState("");

  useEffect(() => {
    let active = true;
    const controller = new AbortController();
    setLoading(true);
    setError("");
    void getStudentGroup(apiBaseUrl, session, tenantId, classroomId, groupId, controller.signal)
      .then((value) => {
        if (active) setGroup(value);
      })
      .catch((reason: unknown) => {
        if (active) setError(errorMessage(reason, "Không thể tải nhóm học sinh."));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
      controller.abort();
    };
  }, [session, tenantId, classroomId, groupId, version]);

  useEffect(() => {
    if (!loadCandidates) return;
    let active = true;
    setCandidatesLoading(true);
    setCandidatesError("");
    void listClassroomEnrollments(
      apiBaseUrl,
      session,
      tenantId,
      classroomId,
      rosterPage,
      CANDIDATE_PAGE_SIZE,
    )
      .then((page) => {
        if (!active) return;
        setRoster((items) => (rosterPage === 0 ? page.items : [...items, ...page.items]));
        setHasMore(page.hasNext);
      })
      .catch((reason: unknown) => {
        if (active) setCandidatesError(errorMessage(reason, "Không thể tải danh sách học sinh."));
      })
      .finally(() => {
        if (active) setCandidatesLoading(false);
      });
    return () => {
      active = false;
    };
  }, [session, tenantId, classroomId, rosterPage, rosterVersion, loadCandidates]);

  // Only students already in THIS group are excluded; membership in other groups is allowed.
  const candidates = useMemo(() => {
    const members = new Set(
      group?.members
        .filter((member) => member.enrollmentStatus === "ACTIVE")
        .map((member) => member.enrollmentId),
    );
    const seen = new Set<string>();
    return roster.filter((student) => {
      if (student.status !== "ACTIVE" || members.has(student.id) || seen.has(student.id))
        return false;
      seen.add(student.id);
      return true;
    });
  }, [group, roster]);

  async function add(enrollmentIds: string[]) {
    const ids = [...new Set(enrollmentIds)];
    if (!ids.length || busy.current) return false;
    busy.current = true;
    setAdding(true);
    setError("");
    setNotice("");
    try {
      const updated = await addStudentGroupMembers(
        apiBaseUrl,
        session,
        tenantId,
        classroomId,
        groupId,
        ids,
      );
      setGroup(updated);
      setNotice(`Đã thêm ${ids.length} học sinh vào nhóm.`);
      onChanged?.();
      return true;
    } catch (reason) {
      setError(errorMessage(reason, "Không thể thêm học sinh vào nhóm."));
      return false;
    } finally {
      busy.current = false;
      setAdding(false);
    }
  }

  async function remove(member: StudentGroupMember) {
    if (busy.current) return false;
    busy.current = true;
    setRemovingId(member.enrollmentId);
    setError("");
    setNotice("");
    try {
      await removeStudentGroupMember(
        apiBaseUrl,
        session,
        tenantId,
        classroomId,
        groupId,
        member.enrollmentId,
      );
      setNotice(`Đã bỏ ${member.studentDisplayName || "học sinh"} khỏi nhóm.`);
      setVersion((value) => value + 1);
      onChanged?.();
      return true;
    } catch (reason) {
      setError(errorMessage(reason, "Không thể bỏ học sinh khỏi nhóm."));
      return false;
    } finally {
      busy.current = false;
      setRemovingId("");
    }
  }

  return {
    group,
    loading,
    error,
    notice,
    adding,
    removingId,
    candidates,
    candidatesLoading,
    candidatesError,
    hasMoreCandidates: hasMore,
    loadMoreCandidates: () => setRosterPage((value) => value + 1),
    refresh: () => {
      setVersion((value) => value + 1);
      setRosterPage(0);
      setRosterVersion((value) => value + 1);
    },
    add,
    remove,
  };
}
