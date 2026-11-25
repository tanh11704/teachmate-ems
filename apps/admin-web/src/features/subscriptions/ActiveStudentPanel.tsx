import { ApiError } from "@teachmate/api-client";
import { useEffect, useState } from "react";
import {
  ActiveStudentDisplayName,
  ActiveStudentReconcileDialog,
} from "./ActiveStudentReconcileDialog";
import type {
  ActiveStudentMeterStatus,
  ActiveStudentMonth,
  ActiveStudentPage,
  subscriptionsApi,
} from "./api";

type Props = { workspaceId: string; api: ReturnType<typeof subscriptionsApi> };
type Result<T> = { data: T } | { error: string };
const labels: Record<ActiveStudentMeterStatus, string> = {
  CLOSED: "Đã chốt",
  PROVISIONAL: "Tạm tính",
  MISSING: "Chưa chốt",
};
const monthFormat = new Intl.DateTimeFormat("en-CA", {
  timeZone: "Asia/Ho_Chi_Minh",
  year: "numeric",
  month: "2-digit",
});
const dateFormat = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh",
  dateStyle: "medium",
  timeStyle: "short",
});
const pageButton = "border-line rounded-lg border px-3 py-2 disabled:opacity-50";

function recentMonths() {
  const parts = monthFormat.formatToParts(new Date());
  const year = Number(parts.find((part) => part.type === "year")?.value);
  const month = Number(parts.find((part) => part.type === "month")?.value);
  const format = (offset: number) =>
    new Date(Date.UTC(year, month - 1 + offset, 1)).toISOString().slice(0, 7);
  return { from: format(-5), to: format(0) };
}

export function ActiveStudentPanel({ workspaceId, api }: Props) {
  const [months, setMonths] = useState<Result<ActiveStudentMonth[]>>();
  const [selectedMonth, setSelectedMonth] = useState<string>();
  const [reconcileMonth, setReconcileMonth] = useState<string>();
  const [refresh, setRefresh] = useState(0);
  function reload() {
    setRefresh((value) => value + 1);
  }
  useEffect(() => {
    let active = true;
    const { from, to } = recentMonths();
    async function load() {
      try {
        const result = await api.activeStudentMonths(workspaceId, from, to);
        if (active) setMonths({ data: result.items });
      } catch (cause: unknown) {
        if (active)
          setMonths({
            error:
              cause instanceof ApiError ? cause.message : "Không thể tải số học sinh hoạt động.",
          });
      }
    }
    void load();
    return () => {
      active = false;
    };
  }, [api, workspaceId, refresh]);

  return (
    <section
      aria-label="Học sinh hoạt động"
      className="border-line bg-paper grid gap-3 rounded-xl border p-4"
    >
      <h2 className="text-xl font-bold">Học sinh hoạt động</h2>
      {!months ? (
        <p role="status">Đang tải số học sinh hoạt động…</p>
      ) : "error" in months ? (
        <RetryError
          message={months.error}
          retry={() => {
            setMonths(undefined);
            reload();
          }}
        />
      ) : !months.data.length ? (
        <p role="status">Chưa có dữ liệu theo tháng.</p>
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead>
              <tr className="border-line border-b">
                {[
                  "Tháng",
                  "Trạng thái",
                  "Số học sinh",
                  "Thao tác",
                  "Revision",
                  "Thời điểm tính (giờ VN)",
                ].map((label) => (
                  <th key={label} scope="col" className="px-3 py-2">
                    {label}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {months.data.map((month) => (
                <tr key={month.cycle} className="border-line border-b">
                  <th scope="row" className="px-3 py-2">
                    <button
                      type="button"
                      aria-pressed={selectedMonth === month.cycle}
                      className="text-brand underline"
                      onClick={() => setSelectedMonth(month.cycle)}
                    >
                      {month.cycle}
                    </button>
                  </th>
                  <td className="px-3 py-2">{labels[month.status]}</td>
                  <td className="px-3 py-2 tabular-nums">{month.studentCount}</td>
                  <td className="px-3 py-2">
                    {month.status !== "PROVISIONAL" && (
                      <button
                        type="button"
                        className="text-brand underline"
                        aria-label={`Đối soát tháng ${month.cycle}`}
                        onClick={() => setReconcileMonth(month.cycle)}
                      >
                        Đối soát
                      </button>
                    )}
                  </td>
                  <td className="px-3 py-2 tabular-nums">{month.revision ?? "—"}</td>
                  <td className="px-3 py-2">
                    <time dateTime={month.computedAt}>
                      {dateFormat.format(new Date(month.computedAt))}
                    </time>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {selectedMonth && (
        <Students
          key={`${selectedMonth}:${refresh}`}
          month={selectedMonth}
          workspaceId={workspaceId}
          api={api}
        />
      )}
      {reconcileMonth && (
        <ActiveStudentReconcileDialog
          api={api}
          workspaceId={workspaceId}
          month={reconcileMonth}
          onClose={() => setReconcileMonth(undefined)}
          onSaved={() => {
            setReconcileMonth(undefined);
            reload();
          }}
        />
      )}
    </section>
  );
}

function Students({ api, workspaceId, month }: Props & { month: string }) {
  const [page, setPage] = useState(0);
  const [result, setResult] = useState<Result<ActiveStudentPage>>();
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    let active = true;
    api.activeStudents(workspaceId, month, page).then(
      (data) => {
        if (active) setResult({ data });
      },
      (cause: unknown) => {
        if (active)
          setResult({
            error: cause instanceof ApiError ? cause.message : "Không thể tải danh sách học sinh.",
          });
      },
    );
    return () => {
      active = false;
    };
  }, [api, workspaceId, month, page, attempt]);
  const data = result && "data" in result ? result.data : undefined;
  const loading = !result || (data !== undefined && data.page !== page);
  function goTo(next: number) {
    if (result && "error" in result) setResult(undefined);
    setPage(next);
  }
  return (
    <section aria-label={`Danh sách học sinh tháng ${month}`} className="grid gap-2">
      <h3 className="font-semibold">Học sinh tháng {month}</h3>
      {data && !loading && <p>Tổng {data.total} học sinh</p>}
      {loading ? (
        <p role="status">Đang tải danh sách học sinh…</p>
      ) : result && "error" in result ? (
        <RetryError
          message={result.error}
          retry={() => {
            setResult(undefined);
            setAttempt((value) => value + 1);
          }}
        />
      ) : data?.items.length ? (
        <ul className="grid gap-1">
          {data.items.map((student) => (
            <li key={student.studentId}>
              <ActiveStudentDisplayName {...student} />
            </li>
          ))}
        </ul>
      ) : (
        <p role="status">Không có học sinh trong trang này.</p>
      )}
      {(data || page > 0) && (
        <nav aria-label="Phân trang học sinh" className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            className={pageButton}
            disabled={loading || page === 0}
            onClick={() => goTo(page - 1)}
          >
            Trước
          </button>
          <span>Trang {page + 1}</span>
          <button
            type="button"
            className={pageButton}
            disabled={loading || !data || (page + 1) * data.size >= data.total}
            onClick={() => goTo(page + 1)}
          >
            Sau
          </button>
        </nav>
      )}
    </section>
  );
}

function RetryError({ message, retry }: { message: string; retry: () => void }) {
  return (
    <div className="flex flex-wrap items-center gap-2">
      <p role="alert" className="text-danger">
        {message}
      </p>
      <button type="button" className={pageButton} onClick={retry}>
        Thử lại
      </button>
    </div>
  );
}
