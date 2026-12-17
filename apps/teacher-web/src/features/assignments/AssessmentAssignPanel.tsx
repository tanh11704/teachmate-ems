import { useId, useState } from "react";
import { ConfirmDialog } from "@teachmate/ui";
import type { Assessment, AssessmentPublicationSummary } from "../assessments/api";
import { publishPanelId } from "../assessments/AssessmentPublishPanel";
import {
  IconAlert,
  IconCalendar,
  IconInfo,
  IconLayers,
  IconUser,
  IconUsers,
} from "../assessments/ui/icons";
import { plain } from "../curriculum/searchText";
import { ConceptPicker } from "../questions/ConceptPicker";
import type { AssignmentTargetType } from "./api";
import { AssignmentList, Illustration } from "./AssignmentList";
import { assignmentImages } from "./assets";
import { studentName, targetHints, targetLabels, time } from "./assignmentLabels";
import {
  MAX_CONCEPTS,
  useAssessmentAssignments,
  type AssessmentAssignmentsState,
} from "./useAssessmentAssignments";

export const assignPanelId = "assessment-assign";
const control =
  "border-line bg-paper min-h-11 w-full min-w-0 rounded-md border px-3 disabled:opacity-60";
const targets: AssignmentTargetType[] = ["CLASSROOM", "GROUP", "STUDENTS"];
const targetIcons = { CLASSROOM: IconUsers, GROUP: IconLayers, STUDENTS: IconUser };

export function AssessmentAssignPanel({
  assessment,
  publication,
  initialScopeAssignmentId,
  initialResultsAssignmentId,
}: {
  assessment: Assessment;
  publication: AssessmentPublicationSummary | null;
  initialScopeAssignmentId?: string;
  initialResultsAssignmentId?: string;
}) {
  const state = useAssessmentAssignments(assessment, publication);
  const titleId = useId();
  const policyWindow = state.policyWindow;
  return (
    <section
      id={assignPanelId}
      aria-labelledby={titleId}
      className="assessment-composer border-line bg-paper min-w-0 scroll-mt-6 rounded-xl border p-4 sm:p-5"
    >
      <header className="flex min-w-0 items-start gap-3">
        <span className="bg-brand-soft text-brand shrink-0 rounded-lg p-2">
          <IconUsers className="size-5" />
        </span>
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
            <h2 id={titleId} className="mr-auto text-lg font-bold">
              Giao bài
            </h2>
            {state.canRead && publication && !state.loading && (
              <span className="border-brand/20 bg-brand-soft text-brand rounded-full border px-3 py-1 text-sm font-semibold">
                {state.assignments.length} lần giao
              </span>
            )}
          </div>
          {publication && (
            <p className="text-muted mt-1 flex flex-wrap gap-x-1.5 text-sm">
              <span className="text-ink font-semibold">Bản {publication.revisionNumber}</span>
              {policyWindow?.opensAt && policyWindow.closesAt && (
                <>
                  <span aria-hidden="true">·</span>
                  <span className="whitespace-nowrap">Mở {time(policyWindow.opensAt)}</span>
                  <span aria-hidden="true">→</span>
                  <span className="whitespace-nowrap">đóng {time(policyWindow.closesAt)}</span>
                </>
              )}
            </p>
          )}
        </div>
      </header>
      {!state.canRead ? (
        <p className="text-muted text-sm">Bạn không có quyền xem danh sách giao bài.</p>
      ) : !publication ? (
        <div className="blueprint-callout">
          <IconInfo className="text-brand size-5" />
          <span className="min-w-0 flex-1">Phát hành đề trước khi giao bài.</span>
          <a
            href={`#${publishPanelId}`}
            className="text-brand cursor-pointer font-semibold underline-offset-2 hover:underline focus-visible:outline-2"
          >
            Đến phần phát hành ↑
          </a>
        </div>
      ) : state.loading ? (
        <p role="status">Đang tải danh sách giao bài…</p>
      ) : state.error ? (
        <div role="alert" className="blueprint-callout blueprint-callout-danger">
          <IconAlert />
          <span className="min-w-0 flex-1">{state.error}</span>
          <button type="button" className="assessment-button cursor-pointer" onClick={state.reload}>
            Thử lại
          </button>
        </div>
      ) : (
        <div className="grid min-w-0 gap-5 2xl:grid-cols-[minmax(0,1fr)_minmax(0,2fr)]">
          <div className="grid min-w-0 content-start gap-4">
            {state.success && <SuccessCallout state={state} />}
            {state.canManage ? (
              <AssignForm state={state} revision={publication.revisionNumber} />
            ) : (
              <p className="blueprint-callout text-muted">
                <IconInfo className="size-5" />
                Bạn chỉ có quyền xem danh sách giao bài.
              </p>
            )}
          </div>
          <div className="grid min-w-0 content-start gap-3">
            <h3 className="text-muted text-sm font-semibold uppercase tracking-wide">Đã giao</h3>
            <AssignmentList
              assignments={state.assignments}
              classrooms={state.classrooms}
              canManage={state.canManage}
              canReleaseFeedback={state.canReleaseFeedback}
              initialScopeAssignmentId={initialScopeAssignmentId}
              initialResultsAssignmentId={initialResultsAssignmentId}
              onSupplement={(assignment) => {
                state.prefillLateJoiners(assignment);
                document
                  .getElementById(`${assignPanelId}-form`)
                  ?.scrollIntoView?.({ block: "start", behavior: "smooth" });
              }}
            />
          </div>
        </div>
      )}
    </section>
  );
}

function SuccessCallout({ state }: { state: AssessmentAssignmentsState }) {
  const success = state.success!;
  return (
    <div
      role="status"
      className="blueprint-callout blueprint-callout-success flex-col text-center sm:flex-row sm:text-left"
    >
      <Illustration image={assignmentImages.assignSuccess} />
      <p className="min-w-0 flex-1">
        <strong className="block text-base">
          Đã giao cho {success.recipientCount} học sinh lúc {time(success.assignedAt)}
        </strong>
        Học sinh vào lớp sau sẽ không tự nhận bài; bạn có thể giao bài bổ sung cho các em.
      </p>
    </div>
  );
}

function AssignForm({ state, revision }: { state: AssessmentAssignmentsState; revision: number }) {
  const id = useId();
  const { form, fieldErrors: errors } = state;
  const supplementary = form.kind === "SUPPLEMENTARY";
  const policyWindow = state.policyWindow;
  const reason = state.busy
    ? "Đang giao bài, vui lòng chờ."
    : state.selectableClassrooms.length === 0
      ? "Chưa có lớp đang hoạt động để giao bài."
      : state.submitError;
  const describe = (field: keyof typeof errors) => (errors[field] ? `${id}-${field}` : undefined);
  const fieldError = (field: keyof typeof errors) =>
    errors[field] ? (
      <span id={`${id}-${field}`} className="text-danger text-sm">
        {errors[field]}
      </span>
    ) : null;
  return (
    <>
      <form
        id={`${assignPanelId}-form`}
        noValidate
        className="grid min-w-0 scroll-mt-6 gap-4 sm:grid-cols-2"
        aria-busy={state.busy}
        onSubmit={(event) => {
          event.preventDefault();
          state.requestConfirm();
        }}
      >
        <label className="blueprint-field sm:col-span-2" htmlFor={`${id}-class`}>
          <span className="blueprint-field-label">Lớp</span>
          <select
            id={`${id}-class`}
            className={control}
            value={form.classroomId}
            disabled={state.busy}
            aria-invalid={Boolean(errors.classroomId)}
            aria-describedby={describe("classroomId")}
            onChange={(event) => state.update({ classroomId: event.target.value })}
          >
            <option value="">Chọn lớp…</option>
            {state.selectableClassrooms.map((c) => (
              <option key={c.id} value={c.id}>
                {[
                  c.name,
                  c.subject,
                  c.activeEnrollmentCount !== undefined
                    ? `${c.activeEnrollmentCount} học sinh`
                    : null,
                ]
                  .filter(Boolean)
                  .join(" · ")}
              </option>
            ))}
          </select>
          {fieldError("classroomId")}
        </label>

        <fieldset
          className="grid min-w-0 gap-2 sm:col-span-2"
          aria-describedby={describe("targetType")}
        >
          <legend className="blueprint-field-label mb-2">Giao cho</legend>
          <div className="flex min-w-0 flex-wrap gap-2" role="presentation">
            {targets.map((target) => {
              const Icon = targetIcons[target];
              const disabled = state.busy || (supplementary && target === "CLASSROOM");
              const checked = form.targetType === target;
              return (
                <label
                  key={target}
                  className={`inline-flex min-h-11 flex-1 basis-32 items-center justify-center gap-2 rounded-lg border px-3 py-2 text-sm font-semibold transition-colors has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 ${
                    checked
                      ? "border-brand bg-brand-soft text-brand"
                      : "border-line bg-paper text-ink hover:bg-brand-soft/50"
                  } ${disabled ? "cursor-not-allowed opacity-50" : "cursor-pointer"}`}
                >
                  <input
                    type="radio"
                    name={`${id}-target`}
                    value={target}
                    checked={checked}
                    disabled={disabled}
                    className="sr-only"
                    onChange={() => state.update({ targetType: target })}
                  />
                  <Icon className="size-4" />
                  {targetLabels[target]}
                </label>
              );
            })}
          </div>
          <p className="text-muted text-sm">{targetHints[form.targetType]}</p>
          {fieldError("targetType")}
        </fieldset>

        {form.targetType === "GROUP" && (
          <label className="blueprint-field sm:col-span-2" htmlFor={`${id}-group`}>
            <span className="blueprint-field-label">Tên nhóm</span>
            <input
              id={`${id}-group`}
              className={control}
              value={form.groupLabel}
              maxLength={80}
              disabled={state.busy}
              placeholder="Ví dụ: Nhóm ôn tập hàm số"
              aria-invalid={Boolean(errors.groupLabel)}
              aria-describedby={describe("groupLabel")}
              onChange={(event) => state.update({ groupLabel: event.target.value })}
            />
            {fieldError("groupLabel")}
          </label>
        )}

        {form.targetType !== "CLASSROOM" && <StudentChecklist state={state} />}

        <label className="blueprint-field" htmlFor={`${id}-opens`}>
          <span className="blueprint-field-label">
            <IconCalendar className="size-4" /> Mở lúc
          </span>
          <input
            id={`${id}-opens`}
            type="datetime-local"
            step={60}
            className={control}
            value={form.opensAt}
            disabled={state.busy}
            aria-invalid={Boolean(errors.opensAt)}
            aria-describedby={describe("opensAt") ?? `${id}-window`}
            onChange={(event) => state.update({ opensAt: event.target.value })}
          />
          {fieldError("opensAt")}
        </label>
        <label className="blueprint-field" htmlFor={`${id}-closes`}>
          <span className="blueprint-field-label">
            <IconCalendar className="size-4" /> Đóng lúc
          </span>
          <input
            id={`${id}-closes`}
            type="datetime-local"
            step={60}
            className={control}
            value={form.closesAt}
            disabled={state.busy}
            aria-invalid={Boolean(errors.closesAt)}
            aria-describedby={describe("closesAt") ?? `${id}-window`}
            onChange={(event) => state.update({ closesAt: event.target.value })}
          />
          {fieldError("closesAt")}
        </label>
        <p id={`${id}-window`} className="text-muted text-sm sm:col-span-2">
          Trong khung giờ của bản phát hành:{" "}
          {policyWindow?.opensAt ? time(policyWindow.opensAt) : "không giới hạn"} →{" "}
          {policyWindow?.closesAt ? time(policyWindow.closesAt) : "không giới hạn"} (giờ Việt Nam).
        </p>

        <label className="hover:bg-brand-soft/50 border-line flex cursor-pointer items-start gap-3 rounded-lg border border-dashed p-3 has-[:focus-visible]:outline-2 sm:col-span-2">
          <input
            type="checkbox"
            className="mt-1 size-4 cursor-pointer"
            checked={supplementary}
            disabled={state.busy}
            onChange={(event) =>
              state.update({
                kind: event.target.checked ? "SUPPLEMENTARY" : "STANDARD",
                conceptsConfirmed: false,
              })
            }
          />
          <span className="min-w-0">
            <span className="block font-semibold">
              Bài bổ sung (chẩn đoán tùy chọn) cho học sinh vào muộn
            </span>
            <span className="text-muted block text-sm">
              Chỉ theo các concept lớp đã dạy. Có thể bỏ qua nếu học sinh đã học ở nơi khác. Học
              sinh vẫn nhận bài chung.
            </span>
          </span>
        </label>

        {supplementary && state.session && state.workspaceId && (
          <div className="grid min-w-0 gap-3 sm:col-span-2">
            <ConceptPicker
              session={state.session}
              tenantId={state.workspaceId}
              selected={form.concepts}
              primaryConceptId={null}
              allowPrimary={false}
              maxConcepts={MAX_CONCEPTS}
              error={errors.conceptIds}
              onChange={(concepts) => state.update({ concepts })}
            />
            <label
              className={`flex cursor-pointer items-start gap-3 rounded-lg border p-3 has-[:focus-visible]:outline-2 ${
                errors.conceptsConfirmed ? "border-danger" : "border-line"
              } hover:bg-brand-soft/50`}
            >
              <input
                type="checkbox"
                className="mt-1 size-4 cursor-pointer"
                checked={form.conceptsConfirmed}
                disabled={state.busy}
                aria-invalid={Boolean(errors.conceptsConfirmed)}
                aria-describedby={describe("conceptsConfirmed")}
                onChange={(event) => state.update({ conceptsConfirmed: event.target.checked })}
              />
              <span className="min-w-0">
                <span className="block font-semibold">Tôi xác nhận lớp đã dạy các concept này</span>
                {fieldError("conceptsConfirmed")}
              </span>
            </label>
          </div>
        )}

        <div className="border-line flex min-w-0 flex-wrap items-center gap-3 border-t pt-4 sm:col-span-2">
          <p
            id={`${id}-reason`}
            className={`min-w-0 flex-1 break-words text-sm ${state.submitError ? "text-danger" : "text-muted"}`}
            role={state.submitError ? "alert" : undefined}
          >
            {reason ||
              (form.classroomId
                ? `Sẽ giao bản ${revision} cho ${state.recipientCount} học sinh.`
                : "Chọn lớp và đối tượng để giao bài.")}
          </p>
          <button
            type="submit"
            className="assessment-button assessment-button-primary blueprint-button w-full cursor-pointer disabled:cursor-not-allowed sm:ml-auto sm:w-auto"
            disabled={state.busy || state.selectableClassrooms.length === 0}
            aria-describedby={`${id}-reason`}
          >
            {state.busy ? (
              <>
                <span className="size-4 animate-spin rounded-full border-2 border-current border-t-transparent motion-reduce:animate-none" />
                Đang giao…
              </>
            ) : (
              "Giao bài"
            )}
          </button>
        </div>
      </form>
      {state.confirmOpen && (
        <ConfirmDialog
          title={`Giao bản ${revision} cho ${state.recipientCount} học sinh?`}
          description={`${state.selectedClassroom?.name ?? "Lớp đã chọn"} · ${targetLabels[form.targetType]}${
            form.targetType === "GROUP" ? ` “${form.groupLabel.trim()}”` : ""
          }. Học sinh vào lớp sau khi giao không tự nhận bài này.`}
          confirmLabel="Giao bài"
          busy={state.busy}
          onCancel={() => state.setConfirmOpen(false)}
          onConfirm={() => void state.assign()}
        >
          <p>
            Mở {form.opensAt.replace("T", " ")} → đóng {form.closesAt.replace("T", " ")} (giờ Việt
            Nam). Mỗi học sinh chỉ nhận đề này một lần.
          </p>
          {supplementary && (
            <p className="text-muted mt-2">
              Bài bổ sung theo {form.concepts.length} concept bạn đã xác nhận.
            </p>
          )}
        </ConfirmDialog>
      )}
    </>
  );
}

function StudentChecklist({ state }: { state: AssessmentAssignmentsState }) {
  const id = useId();
  const [search, setSearch] = useState("");
  const { form } = state;
  const selected = new Set(form.enrollmentIds);
  const needle = plain(search);
  const visible = state.activeStudents.filter((s) =>
    plain(`${s.studentDisplayName ?? ""} ${s.studentMaskedEmail ?? ""}`).includes(needle),
  );
  const allVisibleSelected = visible.length > 0 && visible.every((s) => selected.has(s.id));
  const error = state.fieldErrors.enrollmentIds;
  const toggle = (enrollmentId: string, on: boolean) =>
    state.update({
      enrollmentIds: on
        ? [...form.enrollmentIds, enrollmentId]
        : form.enrollmentIds.filter((x) => x !== enrollmentId),
    });
  if (!form.classroomId)
    return <p className="text-muted text-sm sm:col-span-2">Chọn lớp để xem danh sách học sinh.</p>;
  return (
    <fieldset
      className="grid min-w-0 gap-2 sm:col-span-2"
      aria-describedby={error ? `${id}-error` : undefined}
      disabled={state.busy}
    >
      <legend className="blueprint-field-label mb-2">Học sinh</legend>
      <div className="flex min-w-0 flex-wrap items-center gap-2">
        <input
          type="search"
          className={`${control} flex-1 basis-48`}
          placeholder="Tìm theo tên hoặc email"
          aria-label="Tìm học sinh"
          value={search}
          onChange={(event) => setSearch(event.target.value)}
        />
        <button
          type="button"
          className="assessment-button cursor-pointer px-3 text-sm"
          disabled={visible.length === 0}
          onClick={() =>
            state.update({
              enrollmentIds: allVisibleSelected
                ? form.enrollmentIds.filter((x) => !visible.some((s) => s.id === x))
                : [...new Set([...form.enrollmentIds, ...visible.map((s) => s.id)])],
            })
          }
        >
          {allVisibleSelected ? "Bỏ chọn tất cả" : "Chọn tất cả"}
        </button>
        <span
          className="border-brand/20 bg-brand-soft text-brand rounded-full border px-2.5 py-0.5 text-sm font-semibold"
          aria-live="polite"
        >
          Đã chọn {form.enrollmentIds.length}
        </span>
      </div>
      {error && (
        <p id={`${id}-error`} className="text-danger text-sm" role="alert">
          {error}
        </p>
      )}
      {state.rosterLoading ? (
        <p role="status" className="text-muted text-sm">
          Đang tải học sinh…
        </p>
      ) : state.rosterError ? (
        <div role="alert" className="blueprint-callout blueprint-callout-danger">
          <IconAlert />
          <span className="min-w-0 flex-1">{state.rosterError}</span>
          <button
            type="button"
            className="assessment-button cursor-pointer"
            onClick={state.reloadRoster}
          >
            Thử lại
          </button>
        </div>
      ) : state.activeStudents.length === 0 ? (
        <p className="text-muted text-sm">Lớp chưa có học sinh đang tham gia.</p>
      ) : (
        <ul
          aria-label="Danh sách học sinh đang tham gia"
          className="border-line divide-line max-h-80 min-w-0 divide-y overflow-y-auto rounded-lg border"
        >
          {visible.length === 0 && (
            <li className="text-muted p-3 text-sm">Không có học sinh khớp tìm kiếm.</li>
          )}
          {visible.map((student) => {
            const rowError = state.rowErrors[student.id];
            return (
              <li key={student.id} className={rowError ? "bg-danger-soft" : undefined}>
                <label
                  className="hover:bg-brand-soft/50 flex min-w-0 cursor-pointer items-start gap-3 px-3 py-2.5 has-[:focus-visible]:outline-2"
                  data-enrollment-id={student.id}
                >
                  <input
                    type="checkbox"
                    className="mt-1 size-4 shrink-0 cursor-pointer"
                    checked={selected.has(student.id)}
                    aria-invalid={Boolean(rowError)}
                    onChange={(event) => toggle(student.id, event.target.checked)}
                  />
                  <span className="min-w-0 flex-1">
                    <span className="block break-words font-medium">
                      {studentName(student.studentDisplayName)}
                    </span>
                    {student.studentMaskedEmail && (
                      <span className="text-muted block break-all text-sm">
                        {student.studentMaskedEmail}
                      </span>
                    )}
                    {rowError && (
                      <span className="text-danger block text-sm font-medium">{rowError}</span>
                    )}
                  </span>
                </label>
              </li>
            );
          })}
        </ul>
      )}
      {state.rosterTruncated && (
        <p className="text-muted text-sm">Chỉ hiển thị 1.000 học sinh đầu tiên của lớp.</p>
      )}
    </fieldset>
  );
}
