import { useEffect, useMemo, useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import { hasPermission } from "@teachmate/auth";
import { useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { createRequestId } from "../../shared/createRequestId";
import {
  assessmentApi,
  fromVietnamTime,
  toVietnamTime,
  type Assessment,
  type AssessmentPublicationSummary,
} from "../assessments/api";
import {
  listClassroomEnrollments,
  listClassrooms,
  type Classroom,
  type ClassroomStudent,
} from "../classrooms/api";
import type { SelectedConcept } from "../questions/ConceptPicker";
import {
  assignmentApi,
  type AssessmentAssignment,
  type AssignAssessmentRequest,
  type AssignmentKind,
  type AssignmentTargetType,
} from "./api";

const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
const ROSTER_PAGE_SIZE = 100;
const ROSTER_MAX_PAGES = 10;
export const MAX_RECIPIENTS = 500;
export const MAX_CONCEPTS = 100;

export type AssignmentForm = {
  classroomId: string;
  targetType: AssignmentTargetType;
  enrollmentIds: string[];
  groupLabel: string;
  /** `datetime-local` values in Asia/Ho_Chi_Minh. */
  opensAt: string;
  closesAt: string;
  kind: AssignmentKind;
  concepts: SelectedConcept[];
  conceptsConfirmed: boolean;
};
export type AssignmentField =
  | "classroomId"
  | "targetType"
  | "enrollmentIds"
  | "groupLabel"
  | "opensAt"
  | "closesAt"
  | "conceptIds"
  | "conceptsConfirmed";
export type FieldErrors = Partial<Record<AssignmentField, string>>;
export type PolicyWindow = { opensAt: string | null; closesAt: string | null };
export type AssessmentAssignmentsState = ReturnType<typeof useAssessmentAssignments>;

const emptyForm = (policy: PolicyWindow | null): AssignmentForm => ({
  classroomId: "",
  targetType: "CLASSROOM",
  enrollmentIds: [],
  groupLabel: "",
  opensAt: policy?.opensAt ? toVietnamTime(policy.opensAt) : "",
  closesAt: policy?.closesAt ? toVietnamTime(policy.closesAt) : "",
  kind: "STANDARD",
  concepts: [],
  conceptsConfirmed: false,
});

export function useAssessmentAssignments(
  assessment: Assessment,
  publication: AssessmentPublicationSummary | null,
) {
  const publicationId = publication?.id;
  const session = useAuthSession()?.session;
  const workspaceId = useActiveWorkspace()?.activeWorkspace?.workspaceId;
  const can = (permission: string) =>
    Boolean(session && workspaceId && hasPermission(session, permission, workspaceId));
  // Mirrors the server: assigning needs both manage permissions; reading needs manage/review
  // plus classroom read, so learners holding ASSESSMENT_READ never see the list.
  const canManage = can("ASSESSMENT_MANAGE") && can("CLASSROOM_MANAGE");
  const canRead = (can("ASSESSMENT_MANAGE") || can("ASSESSMENT_REVIEW")) && can("CLASSROOM_READ");
  const canReleaseFeedback = can("ASSESSMENT_MANAGE") && can("CLASSROOM_READ");
  const api = useMemo(
    () => (session && workspaceId ? assignmentApi(baseUrl, session, workspaceId) : null),
    [session, workspaceId],
  );
  const [assignments, setAssignments] = useState<AssessmentAssignment[]>([]);
  const [classrooms, setClassrooms] = useState<Classroom[]>([]);
  const [policyWindow, setPolicyWindow] = useState<PolicyWindow | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [reloadKey, setReloadKey] = useState(0);
  const [form, setForm] = useState<AssignmentForm>(() => emptyForm(null));
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});
  const [rowErrors, setRowErrors] = useState<Record<string, string>>({});
  const [submitError, setSubmitError] = useState("");
  const [busy, setBusy] = useState(false);
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [success, setSuccess] = useState<AssessmentAssignment | null>(null);
  const [roster, setRoster] = useState<{
    classroomId: string;
    students: ClassroomStudent[];
    truncated: boolean;
  } | null>(null);
  const [rosterLoading, setRosterLoading] = useState(false);
  const [rosterError, setRosterError] = useState("");
  const [rosterReload, setRosterReload] = useState(0);
  const assignmentId = useRef(createRequestId());
  const scope = useRef("");
  const generation = useRef(0);
  const inFlight = useRef(false);
  /** Publication whose policy window last seeded the schedule fields. */
  const scheduleSource = useRef<string | undefined>(undefined);

  useEffect(() => {
    let active = true;
    generation.current++;
    const nextScope = `${session?.user.id}:${workspaceId}:${assessment.id}`;
    if (scope.current !== nextScope) {
      scope.current = nextScope;
      assignmentId.current = createRequestId();
      setSuccess(null);
      setFieldErrors({});
      setRowErrors({});
      setSubmitError("");
    }
    inFlight.current = false;
    setBusy(false);
    setConfirmOpen(false);
    setLoading(true);
    setError("");
    if (!api || !session || !workspaceId || !canRead || !publicationId) {
      setLoading(false);
      return () => {
        active = false;
      };
    }
    const details = assessmentApi(baseUrl, session, workspaceId);
    void Promise.all([
      api.list(assessment.id),
      canManage ? listClassrooms(baseUrl, session, workspaceId) : Promise.resolve([]),
      details.publication(assessment.id, publicationId).then((value) => ({
        opensAt: value.policy.opensAt ?? null,
        closesAt: value.policy.closesAt ?? null,
      })),
    ])
      .then(([list, rooms, windowValue]) => {
        if (!active) return;
        setAssignments(sortAssignments(list));
        setClassrooms(rooms);
        setPolicyWindow(windowValue);
        if (scheduleSource.current !== publicationId) {
          // A new revision brings a new window: re-seed the schedule so stale times from the
          // previous publication cannot fail validation; keep recipients and scope.
          scheduleSource.current = publicationId;
          assignmentId.current = createRequestId();
          setForm((current) => {
            const defaults = emptyForm(windowValue);
            return { ...current, opensAt: defaults.opensAt, closesAt: defaults.closesAt };
          });
          setFieldErrors((current) => {
            const next = { ...current };
            delete next.opensAt;
            delete next.closesAt;
            return next;
          });
        }
      })
      .catch((reason) => {
        if (active) setError(messageOf(reason, "Không tải được danh sách giao bài."));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
      generation.current++;
    };
  }, [api, session?.user.id, workspaceId, assessment.id, publicationId, canRead, reloadKey]);

  // Roster of the selected class, paged through the classroom API.
  useEffect(() => {
    if (!session || !workspaceId || !form.classroomId || !canManage) return;
    let active = true;
    const classroomId = form.classroomId;
    setRosterLoading(true);
    setRosterError("");
    void (async () => {
      const students: ClassroomStudent[] = [];
      let page = 0;
      let hasNext = true;
      while (hasNext && page < ROSTER_MAX_PAGES) {
        const result = await listClassroomEnrollments(
          baseUrl,
          session,
          workspaceId,
          classroomId,
          page,
          ROSTER_PAGE_SIZE,
        );
        students.push(...result.items);
        hasNext = result.hasNext;
        page++;
      }
      return { classroomId, students, truncated: hasNext };
    })()
      .then((value) => {
        if (active) setRoster(value);
      })
      .catch((reason) => {
        if (active) setRosterError(messageOf(reason, "Không tải được danh sách học sinh."));
      })
      .finally(() => {
        if (active) setRosterLoading(false);
      });
    return () => {
      active = false;
    };
  }, [session?.user.id, workspaceId, form.classroomId, canManage, rosterReload]);

  const currentRoster = roster?.classroomId === form.classroomId ? roster : null;
  const activeStudents = useMemo(
    () => (currentRoster?.students ?? []).filter((s) => s.status === "ACTIVE"),
    [currentRoster],
  );
  const selectableClassrooms = classrooms.filter((c) => c.status === "ACTIVE");
  const selectedClassroom = classrooms.find((c) => c.id === form.classroomId) ?? null;
  const recipientCount =
    form.targetType === "CLASSROOM"
      ? (selectedClassroom?.activeEnrollmentCount ?? activeStudents.length)
      : form.enrollmentIds.length;

  function update(patch: Partial<AssignmentForm>) {
    if (busy) return;
    // A changed request needs a new idempotency id; an unchanged retry keeps the same one.
    assignmentId.current = createRequestId();
    setForm((current) => {
      const next = { ...current, ...patch };
      if (patch.classroomId !== undefined && patch.classroomId !== current.classroomId)
        next.enrollmentIds = patch.enrollmentIds ?? [];
      if (next.kind === "SUPPLEMENTARY" && next.targetType === "CLASSROOM")
        next.targetType = "STUDENTS";
      return next;
    });
    setFieldErrors((current) => {
      const next = { ...current };
      for (const key of Object.keys(patch)) {
        delete next[(key === "concepts" ? "conceptIds" : key) as AssignmentField];
        if (key === "classroomId" || key === "targetType") delete next.enrollmentIds;
      }
      return next;
    });
    if (patch.enrollmentIds || patch.classroomId || patch.targetType) setRowErrors({});
    setSubmitError("");
    setSuccess(null);
  }

  function validate(): FieldErrors {
    const errors: FieldErrors = {};
    if (!form.classroomId) errors.classroomId = "Vui lòng chọn lớp.";
    if (form.targetType !== "CLASSROOM") {
      if (form.enrollmentIds.length === 0)
        errors.enrollmentIds = "Vui lòng chọn ít nhất 1 học sinh.";
      else if (form.enrollmentIds.length > MAX_RECIPIENTS)
        errors.enrollmentIds = `Chỉ chọn tối đa ${MAX_RECIPIENTS} học sinh mỗi lần giao.`;
    }
    if (form.targetType === "GROUP") {
      const label = form.groupLabel.trim();
      if (!label) errors.groupLabel = "Vui lòng nhập tên nhóm.";
      else if (label.length > 80) errors.groupLabel = "Tên nhóm tối đa 80 ký tự.";
    }
    const opens = form.opensAt ? Date.parse(fromVietnamTime(form.opensAt)) : NaN;
    const closes = form.closesAt ? Date.parse(fromVietnamTime(form.closesAt)) : NaN;
    if (Number.isNaN(opens)) errors.opensAt = "Vui lòng chọn thời điểm mở.";
    else if (policyWindow?.opensAt && opens < Date.parse(policyWindow.opensAt))
      errors.opensAt = "Thời điểm mở phải nằm trong khung giờ của bản phát hành.";
    if (Number.isNaN(closes)) errors.closesAt = "Vui lòng chọn thời điểm đóng.";
    else if (!Number.isNaN(opens) && closes <= opens)
      errors.closesAt = "Thời điểm đóng phải sau thời điểm mở.";
    else if (policyWindow?.closesAt && closes > Date.parse(policyWindow.closesAt))
      errors.closesAt = "Thời điểm đóng phải nằm trong khung giờ của bản phát hành.";
    else if (closes <= Date.now()) errors.closesAt = "Thời điểm đóng đã qua.";
    if (form.kind === "SUPPLEMENTARY") {
      if (form.targetType === "CLASSROOM")
        errors.targetType = "Bài bổ sung chỉ giao cho nhóm hoặc từng học sinh.";
      if (form.concepts.length === 0) errors.conceptIds = "Chọn ít nhất 1 concept lớp đã dạy.";
      else if (form.concepts.length > MAX_CONCEPTS)
        errors.conceptIds = `Chọn tối đa ${MAX_CONCEPTS} concept.`;
      if (!form.conceptsConfirmed)
        errors.conceptsConfirmed = "Vui lòng xác nhận lớp đã dạy các concept này.";
    }
    return errors;
  }

  function requestConfirm() {
    if (!canManage || !publication || busy) return;
    const errors = validate();
    setFieldErrors(errors);
    setSubmitError(Object.keys(errors).length ? "Vui lòng kiểm tra các trường được đánh dấu." : "");
    if (Object.keys(errors).length === 0) setConfirmOpen(true);
  }

  function requestBody(): AssignAssessmentRequest {
    const body: AssignAssessmentRequest = {
      publicationId: publication!.id,
      classroomId: form.classroomId,
      targetType: form.targetType,
      opensAt: fromVietnamTime(form.opensAt),
      closesAt: fromVietnamTime(form.closesAt),
      kind: form.kind,
    };
    if (form.targetType !== "CLASSROOM") body.enrollmentIds = [...form.enrollmentIds];
    if (form.targetType === "GROUP") body.groupLabel = form.groupLabel.trim();
    if (form.kind === "SUPPLEMENTARY") {
      body.conceptIds = form.concepts.map((c) => c.conceptId);
      body.conceptsConfirmed = form.conceptsConfirmed;
    }
    return body;
  }

  async function assign() {
    if (!api || !publication || !canManage || inFlight.current) return;
    const token = generation.current;
    const body = requestBody();
    inFlight.current = true;
    setBusy(true);
    setSubmitError("");
    try {
      const created = await api.assign(assessment.id, assignmentId.current, body);
      if (token !== generation.current) return;
      setSuccess(created);
      setConfirmOpen(false);
      setAssignments((current) =>
        sortAssignments([created, ...current.filter((a) => a.id !== created.id)]),
      );
      assignmentId.current = createRequestId();
      setForm((current) => ({
        ...emptyForm(policyWindow),
        classroomId: current.classroomId,
      }));
      setFieldErrors({});
      setRowErrors({});
    } catch (reason) {
      if (token !== generation.current) return;
      setConfirmOpen(false);
      setSubmitError(messageOf(reason, "Không giao được bài. Vui lòng thử lại."));
      if (reason instanceof ApiError) {
        const mapped = mapFieldErrors(reason, body.enrollmentIds ?? []);
        setFieldErrors(mapped.fields);
        setRowErrors(mapped.rows);
      }
    } finally {
      if (token === generation.current) {
        inFlight.current = false;
        setBusy(false);
      }
    }
  }

  /** Prefills a supplementary assignment for late joiners; the teacher still has to confirm. */
  function prefillLateJoiners(assignment: AssessmentAssignment) {
    if (!canManage) return;
    update({
      classroomId: assignment.classroomId,
      targetType: "STUDENTS",
      enrollmentIds: [...assignment.lateJoinerEnrollmentIds],
      kind: "SUPPLEMENTARY",
      conceptsConfirmed: false,
    });
  }

  return {
    session: session ?? null,
    workspaceId: workspaceId ?? null,
    canManage,
    canRead,
    canReleaseFeedback,
    loading,
    error,
    reload: () => setReloadKey((k) => k + 1),
    assignments,
    classrooms,
    selectableClassrooms,
    selectedClassroom,
    policyWindow,
    form,
    update,
    fieldErrors,
    rowErrors,
    submitError,
    busy,
    confirmOpen,
    setConfirmOpen,
    requestConfirm,
    assign,
    success,
    dismissSuccess: () => setSuccess(null),
    activeStudents,
    rosterLoading,
    rosterError,
    rosterTruncated: currentRoster?.truncated ?? false,
    reloadRoster: () => setRosterReload((k) => k + 1),
    recipientCount,
    prefillLateJoiners,
  };
}

function sortAssignments(list: AssessmentAssignment[]) {
  return [...list].sort((a, b) => b.assignedAt.localeCompare(a.assignedAt));
}

const fieldNames: Record<string, AssignmentField> = {
  classroomId: "classroomId",
  targetType: "targetType",
  enrollmentIds: "enrollmentIds",
  groupLabel: "groupLabel",
  opensAt: "opensAt",
  closesAt: "closesAt",
  conceptIds: "conceptIds",
  conceptsConfirmed: "conceptsConfirmed",
  kind: "targetType",
};

export function mapFieldErrors(error: ApiError, enrollmentIds: readonly string[]) {
  const fields: FieldErrors = {};
  const rows: Record<string, string> = {};
  for (const item of error.fieldErrors) {
    const [head, index] = item.field.replace(/^\//, "").split("/");
    if (head === "enrollmentIds" && index !== undefined) {
      const enrollmentId = enrollmentIds[Number(index)];
      if (enrollmentId) rows[enrollmentId] = item.message;
      fields.enrollmentIds ??=
        error.code === "ASSIGNMENT_DUPLICATE_RECIPIENT"
          ? "Một số học sinh đã nhận đề này. Bỏ chọn các em được đánh dấu."
          : "Một số học sinh không còn hợp lệ trong lớp. Bỏ chọn các em được đánh dấu.";
      continue;
    }
    const field = head ? fieldNames[head] : undefined;
    if (field) fields[field] ??= item.message;
  }
  if (error.code === "ASSIGNMENT_DUPLICATE_RECIPIENT" && fields.classroomId)
    fields.classroomId =
      "Một số học sinh trong lớp đã nhận đề này. Hãy chọn “Từng học sinh” cho các em còn lại.";
  return { fields, rows };
}

function messageOf(reason: unknown, fallback: string) {
  return reason instanceof Error && reason.message ? reason.message : fallback;
}
