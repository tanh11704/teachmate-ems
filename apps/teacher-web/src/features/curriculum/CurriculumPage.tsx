import { SearchFilterForm } from "../../components/SearchFilterForm";
import { useRef, useState, type KeyboardEvent, type SyntheticEvent } from "react";
import { AnimatePresence } from "framer-motion";
import { hasPermission, useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import type { LoginSession } from "@teachmate/auth";
import type { ApiFieldError } from "@teachmate/api-client";
import { ActiveIndicator, Button, ConfirmDialog, Dialog } from "@teachmate/ui";
import type { ConceptLink, SaveSubjectInput, Subject, SubjectFilter, SubjectStatus } from "./api";
import { PlatformCurriculum } from "./PlatformCurriculum";
import { SubjectTree } from "./SubjectTree";
import { useSubjects } from "./useSubjects";

const TABS = [
  ["mine", "Chương trình của tôi"],
  ["standard", "Chương trình chuẩn"],
] as const;
type CurriculumTab = (typeof TABS)[number][0];

export function CurriculumPage() {
  const session = useAuthSession()?.session;
  const workspace = useActiveWorkspace()?.activeWorkspace;
  const [tab, setTab] = useState<CurriculumTab>(() =>
    new URLSearchParams(window.location.search).get("tab") === "standard" ? "standard" : "mine",
  );
  const [platformFocus, setPlatformFocus] = useState<{
    subjectId: string;
    conceptId: string;
  } | null>(null);
  const buttons = useRef<(HTMLButtonElement | null)[]>([]);
  if (!session || !workspace) return null;
  const scope = `${session.user.id}:${workspace.workspaceId}`;

  function openPlatformConcept(link: ConceptLink) {
    if (!link.subjectId) return;
    const focus = { subjectId: link.subjectId, conceptId: link.id };
    setPlatformFocus(focus);
    setTab("standard");
    const params = new URLSearchParams(window.location.search);
    params.set("tab", "standard");
    params.set("subject", link.subjectId);
    params.set("concept", link.id);
    const search = params.toString();
    window.history.replaceState(
      null,
      "",
      `${window.location.pathname}${search ? `?${search}` : ""}${window.location.hash}`,
    );
  }

  function select(index: number) {
    setTab(TABS[index][0]);
    buttons.current[index]?.focus();
  }
  function navigate(event: KeyboardEvent<HTMLButtonElement>, index: number) {
    if (!["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) return;
    event.preventDefault();
    const last = TABS.length - 1;
    select(
      event.key === "Home"
        ? 0
        : event.key === "End"
          ? last
          : (index + (event.key === "ArrowRight" ? 1 : last)) % TABS.length,
    );
  }

  return (
    <section>
      <p className="text-brand text-sm font-semibold">{workspace.workspaceName}</p>
      <h1 className="mt-2 text-3xl font-bold">Chương trình học</h1>
      <p className="text-muted mt-3">
        Mỗi môn học gồm các chương, mỗi chương gồm các bài học, mỗi bài học gồm các khái niệm.
      </p>
      <div
        aria-label="Loại chương trình"
        className="border-line mt-6 flex flex-wrap gap-2 border-b pb-3"
        role="tablist"
      >
        {TABS.map(([value, label], index) => (
          <button
            aria-controls={`curriculum-panel-${value}`}
            aria-selected={tab === value}
            className={`relative isolate min-h-11 rounded-md px-4 font-semibold ${tab === value ? "text-brand" : "text-muted hover:bg-app hover:text-ink"}`}
            id={`curriculum-tab-${value}`}
            key={value}
            onClick={() => setTab(value)}
            onKeyDown={(event) => navigate(event, index)}
            ref={(node) => {
              buttons.current[index] = node;
            }}
            role="tab"
            tabIndex={tab === value ? 0 : -1}
            type="button"
          >
            {tab === value && <ActiveIndicator layoutId="curriculum-tab" />}
            {label}
          </button>
        ))}
      </div>
      <WorkspaceCurriculum
        hidden={tab !== "mine"}
        key={scope}
        onOpenPlatform={openPlatformConcept}
        session={session}
        workspace={workspace}
      />
      <div
        aria-labelledby="curriculum-tab-standard"
        hidden={tab !== "standard"}
        id="curriculum-panel-standard"
        role="tabpanel"
      >
        {tab === "standard" && (
          <PlatformCurriculum
            focus={platformFocus ?? undefined}
            key={`${scope}:${platformFocus?.conceptId ?? ""}`}
            onCreateOwn={() => select(0)}
            session={session}
            tenantId={workspace.workspaceId}
          />
        )}
      </div>
    </section>
  );
}

function WorkspaceCurriculum({
  hidden,
  session,
  workspace,
  onOpenPlatform,
}: {
  hidden: boolean;
  session: LoginSession;
  workspace: { workspaceId: string; workspaceName: string };
  onOpenPlatform: (link: ConceptLink) => void;
}) {
  const [createOpen, setCreateOpen] = useState(false);
  const [filter, setFilter] = useState<SubjectFilter>({ status: "ACTIVE" });
  const {
    subjects,
    loading,
    busy,
    error,
    fieldErrors,
    create,
    update,
    archive,
    restore,
    clearErrors,
  } = useSubjects(session, workspace.workspaceId, filter);
  const canAuthor = hasPermission(session, "CONTENT_AUTHOR", workspace.workspaceId);
  const [editing, setEditing] = useState<Subject | null>(null);
  const [archiving, setArchiving] = useState<Subject | null>(null);
  const [restoring, setRestoring] = useState<Subject | null>(null);
  const [selectedId, setSelectedId] = useState("");
  const [notice, setNotice] = useState("");
  const selected = subjects.find((subject) => subject.id === selectedId);

  function search(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setFilter({
      q: String(form.get("q") ?? "").trim(),
      gradeLevel: String(form.get("gradeLevel") ?? "").trim(),
      status: (String(form.get("status") ?? "") || undefined) as SubjectStatus | undefined,
    });
  }
  async function submitCreate(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const formElement = event.currentTarget;
    const input = subjectInput(new FormData(formElement));
    setNotice("");
    if (await create(input)) {
      formElement.reset();
      setNotice(
        `Đã tạo môn “${input.name.trim()}”. Bấm “Soạn chương trình” ở môn đó để thêm chương và bài học.`,
      );
    }
  }
  async function submitEdit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    if (!editing) return;
    const input = subjectInput(new FormData(event.currentTarget));
    if (await update(editing.id, input)) {
      setEditing(null);
      setNotice(`Đã lưu thay đổi cho môn “${input.name.trim()}”.`);
    }
  }
  function openEdit(subject: Subject) {
    clearErrors();
    setNotice("");
    setEditing(subject);
  }

  // Kept mounted while hidden so filters and an unsent form survive switching tabs.
  return (
    <div
      aria-labelledby="curriculum-tab-mine"
      hidden={hidden}
      id="curriculum-panel-mine"
      role="tabpanel"
    >
      {error && !editing && !restoring && (
        <p className="bg-danger-soft text-danger mt-5 rounded-md p-3" role="alert">
          {error}
        </p>
      )}
      {notice && !error && (
        <p className="border-success/30 text-success mt-5 rounded-md border p-3" role="status">
          ✓ {notice}
        </p>
      )}
      {canAuthor && (
        <div className="mt-6 flex justify-end">
          <button
            type="button"
            className={primaryButton}
            aria-expanded={createOpen}
            aria-controls="create-subject-panel"
            onClick={() => setCreateOpen((open) => !open)}
          >
            {createOpen ? "Đóng form tạo" : "Tạo môn học"}
          </button>
        </div>
      )}
      <div
        className={`mt-8 grid items-start gap-6 ${canAuthor && createOpen ? "xl:grid-cols-[1.3fr_.7fr]" : ""}`}
      >
        <div className="min-w-0">
          <h2 className="mb-3 font-semibold">Danh sách môn học</h2>
          <SearchFilterForm
            label="Tìm môn học"
            filtersClassName="sm:grid-cols-2"
            queryName="q"
            queryLabel="Tìm theo tên môn"
            queryPlaceholder="Tìm theo tên môn, ví dụ: Toán"
            defaultQuery={filter.q}
            hasAdvancedFilters={Boolean(filter.gradeLevel || filter.status !== "ACTIVE")}
            onSubmit={search}
            onClear={() => setFilter({ status: "ACTIVE" })}
            resetValues={{ status: "ACTIVE" }}
          >
            <label className={filterLabel}>
              Khối
              <input
                className={`${inputClass} w-full min-w-0`}
                name="gradeLevel"
                placeholder="Ví dụ: Lớp 10"
              />
            </label>
            <label className={filterLabel}>
              Hiển thị
              <select
                className={`${inputClass} w-full min-w-0`}
                defaultValue="ACTIVE"
                name="status"
              >
                <option value="ACTIVE">Môn đang dùng</option>
                <option value="ARCHIVED">Môn đã lưu trữ</option>
                <option value="">Tất cả môn</option>
              </select>
            </label>
          </SearchFilterForm>
          {loading ? (
            <p className="mt-6" role="status">
              Đang tải môn học…
            </p>
          ) : !subjects.length ? (
            <p className="border-line bg-paper text-muted mt-6 rounded-xl border border-dashed p-8">
              {filter.q || filter.gradeLevel
                ? "Không tìm thấy môn học phù hợp. Hãy thử xóa bớt từ khóa rồi bấm “Tìm”."
                : canAuthor && filter.status === "ACTIVE"
                  ? "Chưa có môn học nào. Bấm “Tạo môn học” để thêm môn học đầu tiên."
                  : "Chưa có môn học nào ở mục này."}
            </p>
          ) : (
            <ul className="mt-6 grid gap-3">
              {subjects.map((subject) => (
                <li
                  className={`border-line bg-paper flex flex-wrap items-center gap-3 rounded-xl border p-4 ${subject.status === "ARCHIVED" ? "bg-app/60" : ""}`}
                  key={subject.id}
                >
                  <div className="min-w-0 flex-1">
                    <h2 className="break-words text-lg font-bold">{subject.name}</h2>
                    <p className="text-muted break-words text-sm">
                      {subject.gradeLevel}
                      {subject.framework && ` · ${subject.framework}`}
                      {subject.status === "ARCHIVED" && (
                        <span className="bg-app text-muted ml-2 inline-block rounded-full px-2 py-0.5 text-xs font-semibold">
                          Đã lưu trữ
                        </span>
                      )}
                    </p>
                  </div>
                  <button
                    className={primaryButton}
                    onClick={() => setSelectedId(subject.id)}
                    type="button"
                  >
                    {canAuthor && subject.status === "ACTIVE"
                      ? "Soạn chương trình"
                      : "Xem chương trình"}
                  </button>
                  {canAuthor && subject.status === "ARCHIVED" && (
                    <Button
                      className={secondaryButton}
                      disabled={busy}
                      onClick={() => {
                        clearErrors();
                        setNotice("");
                        setRestoring(subject);
                      }}
                      type="button"
                    >
                      <span aria-hidden="true">↶ </span>Khôi phục
                    </Button>
                  )}
                  {canAuthor && subject.status === "ACTIVE" && (
                    <>
                      <button
                        className={secondaryButton}
                        onClick={() => openEdit(subject)}
                        type="button"
                      >
                        Sửa thông tin
                      </button>
                      <button
                        className={secondaryButton}
                        onClick={() => setArchiving(subject)}
                        type="button"
                      >
                        Lưu trữ
                      </button>
                    </>
                  )}
                </li>
              ))}
            </ul>
          )}
        </div>
        {canAuthor ? (
          <div
            id="create-subject-panel"
            hidden={!createOpen}
            className="order-first min-w-0 xl:order-last"
          >
            <form
              aria-label="Tạo môn học"
              className="border-line bg-paper rounded-xl border p-6 shadow-sm"
              onSubmit={(event) => void submitCreate(event)}
            >
              <h2 className="text-2xl font-bold">Tạo môn học</h2>
              <p className="text-muted mt-2 text-sm leading-6">
                Điền tên môn và khối lớp. Sau khi tạo, bạn sẽ thêm chương và bài học cho môn này.
              </p>
              <SubjectFields fieldErrors={editing ? [] : fieldErrors} idPrefix="create" />
              <button className={`${primaryButton} mt-7 w-full`} disabled={busy} type="submit">
                {busy ? "Đang lưu…" : "Tạo môn học"}
              </button>
            </form>
          </div>
        ) : (
          <aside className="border-line bg-paper rounded-xl border p-6 shadow-sm">
            <p className="text-brand text-xs font-bold uppercase tracking-[.12em]">Chỉ xem</p>
            <h2 className="mt-2 text-xl font-bold">Bạn không có quyền soạn chương trình</h2>
          </aside>
        )}
      </div>
      <AnimatePresence>
        {selected && (
          <SubjectTree
            key={selected.id}
            canAuthor={canAuthor}
            session={session}
            subject={selected}
            tenantId={workspace.workspaceId}
            onOpenPlatform={(link) => {
              setSelectedId("");
              onOpenPlatform(link);
            }}
            onClose={() => setSelectedId("")}
          />
        )}
      </AnimatePresence>
      <AnimatePresence>
        {editing && (
          <Dialog
            title={`Sửa thông tin môn “${editing.name}”`}
            onClose={() => setEditing(null)}
            busy={busy}
          >
            <form onSubmit={(event) => void submitEdit(event)}>
              {error && (
                <p className="bg-danger-soft text-danger rounded-md p-3" role="alert">
                  {error}
                </p>
              )}
              <SubjectFields fieldErrors={fieldErrors} idPrefix="edit" subject={editing} />
              <div className="mt-7 flex justify-end gap-3">
                <button className={secondaryButton} onClick={() => setEditing(null)} type="button">
                  Hủy
                </button>
                <button className={primaryButton} disabled={busy} type="submit">
                  {busy ? "Đang lưu…" : "Lưu thay đổi"}
                </button>
              </div>
            </form>
          </Dialog>
        )}
      </AnimatePresence>
      <AnimatePresence>
        {restoring && (
          <ConfirmDialog
            title={`Khôi phục môn “${restoring.name}”?`}
            description="Môn sẽ trở lại mục “Môn đang dùng”. Bạn có thể tiếp tục soạn cây chương trình; các kiến thức đã ẩn vẫn giữ trạng thái hiện tại."
            confirmLabel="Khôi phục môn"
            busy={busy}
            onCancel={() => {
              setRestoring(null);
              clearErrors();
            }}
            onConfirm={() =>
              void restore(restoring.id).then((success) => {
                if (!success) return;
                setNotice(
                  `Đã khôi phục môn “${restoring.name}”. Chọn “Môn đang dùng” để tiếp tục soạn chương trình.`,
                );
                setRestoring(null);
              })
            }
          >
            {error && (
              <p className="bg-danger-soft text-danger mt-4 rounded-md p-3" role="alert">
                {error}
              </p>
            )}
          </ConfirmDialog>
        )}
      </AnimatePresence>
      <AnimatePresence>
        {archiving && (
          <ConfirmDialog
            title={`Lưu trữ môn “${archiving.name}”?`}
            description="Môn sẽ chuyển sang mục “Môn đã lưu trữ”. Bạn vẫn xem được nội dung nhưng không thể thêm hoặc sửa nữa."
            confirmLabel="Lưu trữ môn"
            warning
            busy={busy}
            onCancel={() => setArchiving(null)}
            onConfirm={() =>
              void archive(archiving.id).then((success) => {
                if (!success) return;
                setNotice(`Đã lưu trữ môn “${archiving.name}”.`);
                setArchiving(null);
              })
            }
          />
        )}
      </AnimatePresence>
    </div>
  );
}

function SubjectFields({
  idPrefix,
  subject,
  fieldErrors,
}: {
  idPrefix: string;
  subject?: Subject;
  fieldErrors: ApiFieldError[];
}) {
  const fields = [
    {
      name: "name",
      label: "Tên môn học",
      placeholder: "Ví dụ: Toán",
      maxLength: 160,
      required: true,
    },
    {
      name: "gradeLevel",
      label: "Khối lớp",
      placeholder: "Ví dụ: Lớp 10",
      maxLength: 80,
      required: true,
    },
    {
      name: "framework",
      label: "Bộ chương trình (có thể để trống)",
      placeholder: "Ví dụ: GDPT 2018",
      maxLength: 120,
      required: false,
    },
  ] as const;
  return fields.map((field) => {
    const id = `${idPrefix}-subject-${field.name}`;
    const fieldError = fieldErrors.find((item) => item.field === `/${field.name}`);
    return (
      <label className="mt-5 block text-sm font-semibold" htmlFor={id} key={field.name}>
        {field.label}
        <input
          aria-describedby={fieldError ? `${id}-error` : undefined}
          aria-invalid={Boolean(fieldError)}
          className={`${inputClass} mt-2 w-full font-normal`}
          defaultValue={subject?.[field.name] ?? ""}
          id={id}
          maxLength={field.maxLength}
          name={field.name}
          placeholder={field.placeholder}
          required={field.required}
        />
        {fieldError && (
          <span className="text-danger mt-1 block font-normal" id={`${id}-error`}>
            {fieldError.message}
          </span>
        )}
      </label>
    );
  });
}

function subjectInput(form: FormData): SaveSubjectInput {
  return {
    name: String(form.get("name") ?? ""),
    gradeLevel: String(form.get("gradeLevel") ?? ""),
    framework: String(form.get("framework") ?? ""),
  };
}

const inputClass =
  "border-line bg-paper focus:border-brand rounded-md border px-4 py-3 outline-none transition";
const primaryButton =
  "bg-brand cursor-pointer rounded-md px-4 py-2.5 font-semibold text-white enabled:hover:brightness-95 disabled:cursor-wait disabled:opacity-60";
const filterLabel = "grid gap-1 text-sm font-semibold";
const secondaryButton =
  "border-line hover:border-brand hover:bg-brand-soft text-brand cursor-pointer rounded-md border px-4 py-2 font-semibold";
