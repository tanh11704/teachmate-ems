import { useState, useRef } from "react";
import type { LoginSession } from "@teachmate/auth";
import { Button, ConfirmDialog } from "@teachmate/ui";
import { useRosterImport } from "./useRosterImport";
const cell =
  "block px-3 py-2 before:mr-2 before:font-semibold before:content-[attr(data-label)] sm:table-cell sm:before:content-none wrap-break-word";
export function RosterImport({
  session,
  tenantId,
  classroomId,
  onChanged,
}: {
  session: LoginSession;
  tenantId: string;
  classroomId: string;
  onChanged: () => void;
}) {
  const state = useRosterImport(session, tenantId, classroomId, onChanged);
  const inputRef = useRef<HTMLInputElement>(null);
  const [column, setColumn] = useState("");
  const [confirming, setConfirming] = useState(false);
  const rows = state.report?.rows ?? state.preview?.rows;
  return (
    <section aria-label="Nhập danh sách học sinh" className="space-y-4">
      <p className="text-muted">
        Tạo lời mời chờ học sinh chấp nhận, chưa ghi danh ngay. Lời mời có hiệu lực 7 ngày (168
        giờ).
      </p>
      {!state.report && (
        <div className="flex flex-wrap items-end gap-3">
          <label className="block min-w-0 flex-1 font-semibold">
            Tệp CSV
            <input
              ref={inputRef}
              className="border-line mt-2 block w-full rounded-md border p-2"
              type="file"
              accept=".csv,text/csv"
              disabled={state.busy}
              aria-describedby="roster-import-help"
              onChange={(event) => state.choose(event.target.files?.[0] ?? null)}
            />
          </label>
          <Button
            className="border-brand text-brand enabled:hover:bg-brand-soft w-full rounded-md border px-4 py-2 font-semibold disabled:opacity-50 sm:w-auto"
            disabled={!state.file || state.busy}
            onClick={() => void state.read(column || undefined)}
          >
            {" "}
            {state.phase === "previewing" ? "Đang đọc tệp…" : "Xem trước"}
          </Button>
        </div>
      )}
      {!state.preview && !state.report && (
        <label className="block text-sm">
          Tên cột email (nếu khác email)
          <input
            className="border-line mt-1 block w-full rounded-md border p-2"
            value={column}
            disabled={state.busy}
            onChange={(event) => setColumn(event.target.value)}
          />
        </label>
      )}
      <p id="roster-import-help" className="text-muted text-sm">
        Cột email bắt buộc, tối đa 500 dòng và 1 MiB. Lưu dưới dạng CSV UTF-8.
      </p>
      {state.error && (
        <p role="alert" className="bg-danger-soft text-danger rounded-md p-3">
          {state.error}
        </p>
      )}
      {state.busy && (
        <p role="status">{state.phase === "previewing" ? "Đang đọc tệp…" : "Đang tạo lời mời…"}</p>
      )}
      {state.preview && !state.report && (
        <>
          <label className="block font-semibold">
            Cột email
            <select
              className="border-line mt-2 block w-full rounded-md border p-2 sm:w-auto"
              value={state.preview.emailColumn}
              disabled={state.busy}
              onChange={(event) => void state.read(event.target.value)}
            >
              {state.preview.headers.map((header) => (
                <option key={header}>{header}</option>
              ))}
            </select>
          </label>
          <p>
            Sẽ mời {state.preview.summary.create} · Bỏ qua {state.preview.summary.skip} · Lỗi{" "}
            {state.preview.summary.fail}
          </p>
        </>
      )}
      <p aria-live="polite" aria-atomic="true">
        {state.report
          ? `Lời mời đã tạo ${state.report.created} · Bỏ qua ${state.report.skipped} · Lỗi ${state.report.failed}`
          : ""}
      </p>
      {rows && (
        <div
          role="region"
          aria-label={state.report ? "Báo cáo nhập danh sách" : "Xem trước danh sách"}
          tabIndex={0}
          className="overflow-x-auto rounded-md"
        >
          <table className="block w-full table-fixed text-left text-sm sm:table">
            <thead className="hidden sm:table-header-group">
              <tr>
                {[
                  "Dòng",
                  "Email/định danh",
                  ...(!state.report ? ["Tên học sinh"] : []),
                  "Kết quả",
                  "Lý do",
                ].map((label) => (
                  <th
                    className={`px-3 py-2 ${label === "Dòng" ? "w-16" : ""}`}
                    key={label}
                    scope="col"
                  >
                    {label}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="block sm:table-row-group">
              {rows.map((row) => (
                <tr
                  key={row.rowNumber}
                  className={`border-line mb-3 block rounded-md border sm:table-row ${["FAIL", "FAILED"].includes(row.outcome) ? "bg-danger-soft" : ""}`}
                >
                  <td data-label="Dòng" className={cell}>
                    {row.rowNumber}
                  </td>
                  <td data-label="Email/định danh" className={cell}>
                    {row.maskedEmail ?? "Không xác định"}
                  </td>
                  {!state.report && (
                    <td data-label="Tên học sinh" className={cell}>
                      {"studentDisplayName" in row
                        ? (row.studentDisplayName ?? "Chưa cập nhật tên")
                        : ""}
                    </td>
                  )}
                  <td data-label="Kết quả" className={cell}>
                    {
                      {
                        INVITE: "Sẽ mời",
                        SKIP: "Bỏ qua",
                        FAIL: "Lỗi",
                        INVITED: "Đã tạo lời mời",
                        SKIPPED: "Bỏ qua",
                        FAILED: "Lỗi",
                      }[row.outcome]
                    }
                  </td>
                  <td data-label="Lý do" className={cell}>
                    {row.reason}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <div className="flex flex-wrap gap-3">
        {state.preview && !state.report && (
          <Button
            className="bg-brand w-full rounded-md px-4 py-2 font-semibold text-white enabled:hover:brightness-95 disabled:opacity-50 sm:w-auto"
            disabled={state.busy || state.preview.summary.create === 0}
            onClick={() => setConfirming(true)}
          >
            Xác nhận nhập
          </Button>
        )}
        {(state.preview || state.report) && (
          <Button
            className="border-brand text-brand enabled:hover:bg-brand-soft w-full rounded-md border px-4 py-2 font-semibold disabled:opacity-50 sm:w-auto"
            disabled={state.busy}
            onClick={() => {
              state.choose(null);
              setColumn("");
              if (inputRef.current) inputRef.current.value = "";
            }}
          >
            Chọn tệp khác
          </Button>
        )}
      </div>
      {confirming && (
        <ConfirmDialog
          title={`Tạo ${state.preview?.summary.create ?? 0} lời mời vào lớp?`}
          description="Học sinh chỉ được ghi danh sau khi tự chấp nhận lời mời trong 7 ngày."
          confirmLabel="Tạo lời mời"
          busy={state.phase === "importing"}
          onCancel={() => setConfirming(false)}
          onConfirm={() => {
            void state.commit().then(() => setConfirming(false));
          }}
        />
      )}
    </section>
  );
}
