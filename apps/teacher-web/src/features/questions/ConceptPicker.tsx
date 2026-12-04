import { useId, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { Button } from "@teachmate/ui";
import type { QuestionConceptMapping } from "./api";
import { plain } from "../curriculum/searchText";
import { useConceptOptions, type ConceptSource } from "./useConceptOptions";

export type SelectedConcept = Omit<QuestionConceptMapping, "primary">;
export type ConceptPickerProps = {
  session: LoginSession;
  tenantId: string;
  selected: readonly SelectedConcept[];
  primaryConceptId: string | null;
  error?: string;
  /** Assignment scopes have no primary concept; question tagging keeps the default. */
  allowPrimary?: boolean;
  /** Question tagging caps at 12; assignment scopes allow more. */
  maxConcepts?: number;
  defaultSource?: ConceptSource;
  onChange: (selected: SelectedConcept[], primaryConceptId: string | null) => void;
};
const sourceLabels = { WORKSPACE: "Chương trình của tôi", PLATFORM: "Chương trình chuẩn" };
const control =
  "border-line bg-paper min-h-11 min-w-0 rounded-md border px-3 focus-visible:outline-2 focus-visible:outline-brand focus-visible:outline-offset-2";
const button = `${control} hover:bg-brand-soft disabled:opacity-50`;
const unavailable = "Khái niệm không còn hiển thị";
const DEFAULT_MAX_CONCEPTS = 12;

export function ConceptPicker(props: ConceptPickerProps) {
  // Reset browsing when moving to another account or workspace; selections belong to the caller.
  return <PickerContent key={`${props.tenantId}:${props.session.user.id}`} {...props} />;
}

function PickerContent({
  session,
  tenantId,
  selected,
  primaryConceptId,
  error,
  allowPrimary = true,
  maxConcepts = DEFAULT_MAX_CONCEPTS,
  defaultSource = "WORKSPACE",
  onChange,
}: ConceptPickerProps) {
  const id = useId();
  const [source, setSource] = useState<ConceptSource>(defaultSource);
  const [subjectId, setSubjectId] = useState("");
  const [search, setSearch] = useState("");
  const [removedHidden, setRemovedHidden] = useState<ReadonlySet<string>>(new Set());
  const state = useConceptOptions(session, tenantId, source, subjectId);
  const needle = plain(search);
  const options = state.options.filter((item) =>
    plain(`${item.name} ${item.lessonName}`).includes(needle),
  );
  function remove(conceptId: string) {
    if (selected.some((item) => item.conceptId === conceptId && !item.selectable)) {
      setRemovedHidden((ids) => new Set([...ids, conceptId]));
    }
    onChange(
      selected.filter((item) => item.conceptId !== conceptId),
      primaryConceptId === conceptId ? null : primaryConceptId,
    );
  }
  return (
    <fieldset
      className="border-line min-w-0 space-y-3 rounded-lg border p-3 sm:space-y-4 sm:p-4"
      aria-describedby={error ? `${id}-error` : undefined}
    >
      <legend className="px-1 font-semibold">Khái niệm trong chương trình</legend>
      {error && (
        <p className="text-danger" id={`${id}-error`} role="alert">
          {error}
        </p>
      )}
      <div className="grid gap-3 sm:grid-cols-2">
        <label className="grid min-w-0 gap-1" htmlFor={`${id}-source`}>
          Nguồn chương trình
          <select
            className={`${control} w-full cursor-pointer`}
            id={`${id}-source`}
            value={source}
            onChange={(event) => {
              setSource(event.target.value === "PLATFORM" ? "PLATFORM" : "WORKSPACE");
              setSubjectId("");
              setSearch("");
            }}
          >
            <option value="WORKSPACE">Chương trình của tôi</option>
            <option value="PLATFORM">Chương trình chuẩn</option>
          </select>
        </label>
        <label className="grid min-w-0 gap-1" htmlFor={`${id}-subject`}>
          Môn học
          <select
            className={`${control} w-full cursor-pointer disabled:cursor-not-allowed`}
            id={`${id}-subject`}
            disabled={!state.subjects.length}
            value={state.selectedSubjectId ?? ""}
            onChange={(event) => setSubjectId(event.target.value)}
          >
            {!state.subjects.length && <option value="">Chưa có môn học</option>}
            {state.subjects.map((subject) => (
              <option key={subject.id} value={subject.id}>
                {subject.name}
              </option>
            ))}
          </select>
        </label>
      </div>
      <label className="grid min-w-0 gap-1" htmlFor={`${id}-search`}>
        Tìm bài học hoặc khái niệm
        <input
          className={`${control} w-full`}
          id={`${id}-search`}
          type="search"
          placeholder="Ví dụ: đạo hàm (gõ không dấu cũng được)"
          value={search}
          onChange={(event) => setSearch(event.target.value)}
        />
      </label>
      {state.error ? (
        <div className="text-danger" role="alert">
          <p>{state.error.message}</p>
          {state.error.canRetry && (
            <Button className={button} type="button" onClick={state.retry}>
              Thử lại
            </Button>
          )}
        </div>
      ) : state.loading ? (
        <p role="status">Đang tải khái niệm…</p>
      ) : !state.subjects.length ? (
        <p>
          Chưa có môn học. Hãy vào mục{" "}
          <a className="text-brand underline" href="/curriculum" target="_blank" rel="noreferrer">
            Chương trình (mở ở tab mới)
          </a>{" "}
          để chuẩn bị nội dung.
        </p>
      ) : !state.options.length ? (
        <p>Môn này chưa có khái niệm.</p>
      ) : !options.length ? (
        <p role="status">Không có kết quả tìm kiếm.</p>
      ) : (
        <ul
          aria-label="Khái niệm có thể chọn"
          className="max-h-52 space-y-2 overflow-y-auto sm:max-h-72"
        >
          {options.map((item) => {
            const chosen = selected.find((value) => value.conceptId === item.conceptId);
            const hidden = chosen?.selectable === false || removedHidden.has(item.conceptId);
            return (
              <li
                className="border-line rounded-md border p-3 [overflow-wrap:anywhere]"
                key={item.conceptId}
              >
                <p className="text-muted text-sm">
                  {item.chapterName} › {item.lessonName}
                </p>
                <label className="flex min-h-11 cursor-pointer items-center gap-2 has-[:disabled]:cursor-not-allowed">
                  <input
                    className="accent-brand focus-visible:outline-brand shrink-0 focus-visible:outline-2 focus-visible:outline-offset-2"
                    type="checkbox"
                    checked={Boolean(chosen)}
                    disabled={hidden || (!chosen && selected.length >= maxConcepts)}
                    onChange={() => {
                      if (chosen) remove(item.conceptId);
                      else if (selected.length < maxConcepts)
                        onChange([...selected, { ...item, selectable: true }], primaryConceptId);
                    }}
                  />
                  {item.name}
                  {hidden && " — Đã ẩn"}
                </label>
              </li>
            );
          })}
        </ul>
      )}
      {selected.length >= maxConcepts && (
        <p role="status">
          Đã chọn tối đa {maxConcepts} khái niệm. Hãy bỏ chọn để thêm khái niệm khác.
        </p>
      )}
      <p className="font-semibold">
        Đã chọn ({selected.length}/{maxConcepts})
      </p>
      {!selected.length ? (
        <p className="text-muted">Chưa chọn khái niệm.</p>
      ) : (
        <ul aria-label="Khái niệm đã chọn" className="space-y-2">
          {selected.map((item) => {
            const name = item.name ?? unavailable;
            const primary = item.conceptId === primaryConceptId;
            return (
              <li
                className="border-line space-y-2 rounded-md border p-3 [overflow-wrap:anywhere]"
                key={item.conceptId}
              >
                <p className="font-semibold">
                  {name}
                  {primary && " — Khái niệm chính"}
                  {!item.selectable && " — Đã ẩn"}
                </p>
                <p className="text-muted text-sm">
                  {[item.subjectName, item.chapterName, item.lessonName]
                    .map((label) => label ?? unavailable)
                    .join(" › ")}
                </p>
                <p className="text-muted text-sm">
                  {item.source ? sourceLabels[item.source] : "Nguồn không còn hiển thị"}
                </p>
                <div className="flex flex-wrap gap-2">
                  {allowPrimary && (
                    <Button
                      className={button}
                      type="button"
                      aria-label={`${primary ? "Bỏ khái niệm chính" : "Đặt làm khái niệm chính"}: ${name}`}
                      aria-pressed={primary}
                      onClick={() => onChange([...selected], primary ? null : item.conceptId)}
                    >
                      {primary ? "Bỏ đặt chính" : "Đặt làm chính"}
                    </Button>
                  )}
                  <Button
                    className={button}
                    type="button"
                    aria-label={`Gỡ ${name}`}
                    onClick={() => remove(item.conceptId)}
                  >
                    Gỡ
                  </Button>
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </fieldset>
  );
}
