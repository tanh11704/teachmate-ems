import { useEffect, useRef, useState, type KeyboardEvent, type SyntheticEvent } from "react";
import type { LoginSession } from "@teachmate/auth";
import { platformWorkspaceId } from "./api";
import { DraftOutline } from "./DraftOutline";
import { primaryButton, secondaryButton } from "./InlineName";
import { PublishStep } from "./PublishStep";
import { ReleaseHistory } from "./ReleaseHistory";
import { ReviewStep } from "./ReviewStep";
import { useDraftCurriculum, type DraftCurriculum } from "./useDraftCurriculum";
import { usePublishing } from "./usePublishing";

const STEPS = ["Soạn nội dung", "Kiểm tra thay đổi", "Phát hành"] as const;

export function TaxonomyPage({ session }: { session: LoginSession }) {
  const tenantId = platformWorkspaceId(session);
  return (
    <>
      <header className="mb-7">
        <p className="text-muted text-xs font-bold uppercase tracking-[.18em]">Nội dung</p>
        <h1 className="font-display mt-1 text-3xl font-bold">Chương trình chuẩn</h1>
        <p className="text-muted mt-2 max-w-3xl leading-7">
          Chương trình dùng chung cho mọi giáo viên. Những gì bạn sửa ở đây chỉ là bản nháp; giáo
          viên chỉ thấy sau khi bạn phát hành.
        </p>
      </header>
      {tenantId ? (
        <Workflow key={session.user.id} session={session} tenantId={tenantId} />
      ) : (
        <div className="border-line bg-paper rounded-xl border p-6" role="alert">
          <h2 className="text-xl font-bold">
            Tài khoản chưa được cấp quyền quản lý chương trình chuẩn
          </h2>
          <p className="text-muted mt-2 leading-7">
            Hãy nhờ bộ phận kỹ thuật cấp vai trò “Quản trị hệ thống” trong không gian “Nền tảng
            TeachMate”. Sau khi được cấp, bạn đăng xuất rồi đăng nhập lại để quyền có hiệu lực.
          </p>
        </div>
      )}
    </>
  );
}

type Step = "edit" | "review" | "publish" | "done";
const STEP_INDEX: Record<Step, number> = { edit: 0, review: 1, publish: 2, done: 2 };

/** Steps only move forward through review, so nothing is published without being seen first. */
function Workflow({ session, tenantId }: { session: LoginSession; tenantId: string }) {
  const [step, setStep] = useState<Step>(() =>
    new URLSearchParams(window.location.search).get("step") === "review" ? "review" : "edit",
  );
  const [reviewNotice, setReviewNotice] = useState("");
  const [publishedVersion, setPublishedVersion] = useState(0);
  const stepper = useRef<HTMLOListElement>(null);
  const moved = useRef(false);
  const publishing = usePublishing(
    session.accessToken,
    tenantId,
    session.user.id,
    step === "review" || step === "publish",
  );
  // Announce the new step to screen readers, but not on the first render.
  useEffect(() => {
    if (moved.current) stepper.current?.focus();
  }, [step]);
  function go(next: Step, notice = "") {
    moved.current = true;
    setReviewNotice(notice);
    setStep(next);
  }
  const current = STEP_INDEX[step];

  return (
    <>
      <ol
        aria-label="Các bước phát hành"
        className="grid gap-2 outline-none sm:grid-cols-3"
        ref={stepper}
        tabIndex={-1}
      >
        {STEPS.map((label, index) => (
          <li
            aria-current={index === current ? "step" : undefined}
            className={`flex items-center gap-3 rounded-xl border p-3 font-semibold ${index === current ? "border-brand bg-brand-soft" : "border-line bg-paper text-muted"}`}
            key={label}
          >
            <span
              className={`grid size-8 shrink-0 place-items-center rounded-full ${index === current ? "bg-brand text-white" : "bg-app"}`}
            >
              {index < current || step === "done" ? "✓" : index + 1}
            </span>
            {label}
          </li>
        ))}
      </ol>
      <div hidden={step !== "edit"}>
        <div className="border-line bg-paper mt-6 flex flex-wrap items-center justify-between gap-3 rounded-xl border p-4">
          <p>Soạn xong? Hãy xem lại những gì sẽ thay đổi trước khi phát hành.</p>
          <button className={primaryButton} onClick={() => go("review")} type="button">
            Tiếp: Kiểm tra thay đổi
          </button>
        </div>
        <DraftEditor tenantId={tenantId} token={session.accessToken} />
      </div>
      {step === "review" && (
        <>
          {reviewNotice && (
            <p className="bg-attention/20 mt-6 rounded-md p-3 font-semibold" role="status">
              {reviewNotice}
            </p>
          )}
          <ReviewStep
            onBack={() => go("edit")}
            onNext={() => go("publish")}
            publishing={publishing}
          />
        </>
      )}
      {step === "publish" && publishing.changes && (
        <PublishStep
          baseVersion={publishing.changes.baseVersion}
          onBack={() => go("review")}
          onOutdated={(message) => go("review", message)}
          onPublished={(version) => {
            setPublishedVersion(version);
            go("done");
          }}
          publishing={publishing}
        />
      )}
      {step === "done" && (
        <div className="border-line bg-paper mt-8 rounded-xl border p-6" role="status">
          <p className="text-xl font-bold">✓ Đã phát hành phiên bản {publishedVersion}</p>
          <p className="text-muted mt-1">Giáo viên đã thấy nội dung mới.</p>
          <button className={`${primaryButton} mt-4`} onClick={() => go("edit")} type="button">
            Về bước Soạn nội dung
          </button>
        </div>
      )}
      <ReleaseHistory accountId={session.user.id} publishing={publishing} />
    </>
  );
}

function DraftEditor({ token, tenantId }: { token: string; tenantId: string }) {
  const [chosenId, setChosenId] = useState("");
  const [addingSubject, setAddingSubject] = useState(false);
  const addSubjectButton = useRef<HTMLButtonElement>(null);
  const formWasOpen = useRef(false);
  const draft = useDraftCurriculum(token, tenantId, chosenId);
  const { subjects, selected, tree } = draft;
  // The trigger is replaced by the form, so focus goes back to it once the form closes.
  useEffect(() => {
    if (addingSubject || !formWasOpen.current) return;
    formWasOpen.current = false;
    addSubjectButton.current?.focus();
  }, [addingSubject]);
  return (
    <div className="mt-8">
      {addingSubject ? (
        <NewSubjectForm
          draft={draft}
          onClose={() => setAddingSubject(false)}
          onCreated={setChosenId}
        />
      ) : (
        !draft.loadingSubjects && (
          <button
            className={`${secondaryButton} mb-4`}
            disabled={draft.busy}
            onClick={() => {
              draft.clearMessages();
              formWasOpen.current = true;
              setAddingSubject(true);
            }}
            ref={addSubjectButton}
            type="button"
          >
            + Thêm môn học
          </button>
        )
      )}
      {draft.loadingSubjects ? (
        <p role="status">Đang tải các môn học…</p>
      ) : subjects.length ? (
        <div aria-label="Chọn môn học" className="flex flex-wrap gap-3" role="group">
          {subjects.map((subject) => (
            <button
              aria-pressed={subject.id === selected?.id}
              className={`min-h-11 rounded-xl border px-4 py-3 text-left ${subject.id === selected?.id ? "border-brand bg-brand-soft" : "border-line bg-paper hover:border-brand"}`}
              disabled={draft.busy}
              key={subject.id}
              onClick={() => setChosenId(subject.id)}
              type="button"
            >
              <span className="block font-bold">{subject.name}</span>
              <span className="text-muted block text-sm">{subject.gradeLevel}</span>
            </button>
          ))}
        </div>
      ) : (
        !draft.loadError && (
          <p className="border-line bg-paper text-muted rounded-xl border border-dashed p-8 text-center">
            Bản nháp chưa có môn học nào.
          </p>
        )
      )}
      {draft.loadError && (
        <div className="bg-danger-soft text-danger mt-6 rounded-md p-4" role="alert">
          <p>{draft.loadError}</p>
          {draft.canRetry && (
            <button className={`${secondaryButton} mt-3`} onClick={draft.retry} type="button">
              Thử lại
            </button>
          )}
        </div>
      )}
      {draft.loadingTree ? (
        <p className="mt-6" role="status">
          Đang tải môn “{selected?.name}”…
        </p>
      ) : (
        tree && <DraftOutline draft={draft} key={tree.subject.id} tree={tree} />
      )}
      {/* Fixed so the outcome of a save stays visible however far down the outline it happened. */}
      <div className="pointer-events-none fixed inset-x-4 bottom-4 z-10 grid justify-items-center">
        <p aria-live="polite" className={draft.notice ? toast : "sr-only"} role="status">
          {draft.notice && `✓ ${draft.notice}`}
        </p>
        {draft.actionError && (
          <p className={`${toastShape} border-danger/30 bg-danger-soft text-danger`} role="alert">
            {draft.actionError}
          </p>
        )}
      </div>
    </div>
  );
}

const SUBJECT_FIELDS = [
  { name: "name", label: "Tên môn", placeholder: "Ví dụ: Vật lí", maxLength: 160, value: "" },
  { name: "gradeLevel", label: "Khối lớp", placeholder: "Ví dụ: Lớp 12", maxLength: 80, value: "" },
  {
    name: "framework",
    label: "Bộ chương trình",
    placeholder: "Ví dụ: GDPT 2018",
    maxLength: 120,
    value: "GDPT 2018",
  },
] as const;

function NewSubjectForm({
  draft,
  onCreated,
  onClose,
}: {
  draft: DraftCurriculum;
  onCreated: (id: string) => void;
  onClose: () => void;
}) {
  async function submit(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const value = (name: string) => String(form.get(name) ?? "");
    const input = {
      name: value("name"),
      gradeLevel: value("gradeLevel"),
      framework: value("framework"),
    };
    if (await draft.createSubject(input, onCreated)) onClose();
  }
  function cancelOnEscape(event: KeyboardEvent<HTMLFormElement>) {
    if (event.key !== "Escape") return;
    event.preventDefault();
    onClose();
  }
  return (
    <form
      aria-label="Thêm môn học"
      className="border-brand/40 bg-brand-soft/40 mb-6 grid gap-3 rounded-xl border p-4 sm:grid-cols-3"
      onKeyDown={cancelOnEscape}
      onSubmit={(event) => void submit(event)}
    >
      {SUBJECT_FIELDS.map((field, index) => (
        <label className="grid gap-1 font-semibold" key={field.name}>
          {field.label}
          <input
            autoFocus={index === 0}
            className="border-line bg-paper focus:border-brand min-h-11 rounded-md border px-3 font-normal outline-none"
            defaultValue={field.value}
            maxLength={field.maxLength}
            name={field.name}
            placeholder={field.placeholder}
            required={field.name !== "framework"}
          />
        </label>
      ))}
      <div className="flex flex-wrap gap-2 sm:col-span-3">
        <button className={primaryButton} disabled={draft.busy} type="submit">
          {draft.busy ? "Đang lưu…" : "Lưu môn học"}
        </button>
        <button className={secondaryButton} onClick={onClose} type="button">
          Hủy
        </button>
      </div>
    </form>
  );
}

const toastShape =
  "pointer-events-auto max-w-xl rounded-xl border px-4 py-3 font-semibold shadow-lg";
const toast = `${toastShape} border-line bg-paper`;
