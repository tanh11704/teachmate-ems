import { useId, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { plain } from "../curriculum/searchText";
import { useConceptOptions, type ConceptSource } from "./useConceptOptions";

export function ConceptFilter({
  session,
  tenantId,
  value,
  label,
  onChange,
}: {
  session: LoginSession;
  tenantId: string;
  value?: string;
  label?: string;
  onChange: (id: string | undefined) => void;
}) {
  const id = useId();
  const [source, setSource] = useState<ConceptSource>("WORKSPACE");
  const [subject, setSubject] = useState("");
  const [search, setSearch] = useState("");
  const state = useConceptOptions(session, tenantId, source, subject);
  const name =
    label ?? state.options.find((item) => item.conceptId === value)?.name ?? "Khái niệm đã chọn";
  const options = state.options.filter((item) =>
    plain(`${item.name} ${item.lessonName}`).includes(plain(search)),
  );
  return (
    <fieldset className="border-line col-span-full min-w-0 space-y-2 rounded-lg border p-3">
      <legend>Lọc theo khái niệm</legend>
      {value && <p>Đang lọc: {name}</p>}
      <div className="grid gap-2 sm:grid-cols-2">
        <label className="grid gap-1" htmlFor={`${id}-source`}>
          Nguồn khái niệm
          <select
            className={control}
            id={`${id}-source`}
            value={source}
            onChange={(event) => {
              setSource(event.target.value === "PLATFORM" ? "PLATFORM" : "WORKSPACE");
              setSubject("");
              setSearch("");
            }}
          >
            <option value="WORKSPACE">Chương trình của tôi</option>
            <option value="PLATFORM">Chương trình chuẩn</option>
          </select>
        </label>
        <label className="grid gap-1" htmlFor={`${id}-subject`}>
          Môn trong chương trình
          <select
            className={control}
            id={`${id}-subject`}
            value={state.selectedSubjectId ?? ""}
            disabled={!state.subjects.length}
            onChange={(event) => setSubject(event.target.value)}
          >
            {!state.subjects.length && <option value="">Chưa có môn</option>}
            {state.subjects.map((item) => (
              <option key={item.id} value={item.id}>
                {item.name}
              </option>
            ))}
          </select>
        </label>
        <label className="grid gap-1" htmlFor={`${id}-search`}>
          Tìm khái niệm để lọc
          <input
            className={control}
            id={`${id}-search`}
            type="search"
            value={search}
            onChange={(event) => setSearch(event.target.value)}
          />
        </label>
        <label className="grid gap-1" htmlFor={`${id}-concept`}>
          Khái niệm lọc
          <select
            className={control}
            id={`${id}-concept`}
            value={value ?? ""}
            disabled={state.loading || Boolean(state.error)}
            onChange={(event) => onChange(event.target.value || undefined)}
          >
            <option value="">Tất cả khái niệm</option>
            {value && !options.some((item) => item.conceptId === value) && (
              <option value={value}>{name}</option>
            )}
            {options.map((item) => (
              <option key={item.conceptId} value={item.conceptId}>
                {item.name} — {item.chapterName} › {item.lessonName}
              </option>
            ))}
          </select>
        </label>
      </div>
      {state.error ? (
        <div role="alert">
          <p>{state.error.message}</p>
          {state.error.canRetry && (
            <button className={control} type="button" onClick={state.retry}>
              Thử lại
            </button>
          )}
        </div>
      ) : state.loading ? (
        <p role="status">Đang tải khái niệm để lọc…</p>
      ) : !state.subjects.length ? (
        <p>Chưa có môn. Hãy vào mục Chương trình để chuẩn bị nội dung.</p>
      ) : !state.options.length ? (
        <p>Môn này chưa có khái niệm.</p>
      ) : (
        !options.length && <p>Không có kết quả tìm khái niệm.</p>
      )}
      {value && (
        <button className={control} type="button" onClick={() => onChange(undefined)}>
          Bỏ lọc khái niệm
        </button>
      )}
    </fieldset>
  );
}
const control =
  "border-line bg-paper min-h-11 min-w-0 rounded-md border px-3 focus-visible:outline-2 focus-visible:outline-brand focus-visible:outline-offset-2";
