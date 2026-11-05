import { useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { Button, ConfirmDialog } from "@teachmate/ui";
import type { ClassroomInvitation } from "./api";
import { useClassroomInvitations } from "./useClassroomInvitations";
export function ClassroomInvitations({
  session,
  onAccepted,
}: {
  session: LoginSession;
  onAccepted: (classroomId: string) => void;
}) {
  const state = useClassroomInvitations(session, onAccepted);
  const [selected, setSelected] = useState<ClassroomInvitation | null>(null);
  return (
    <section
      className="border-line bg-paper space-y-3 rounded-xl border p-5"
      aria-label="Lời mời vào lớp"
    >
      <h2 className="text-xl font-bold">Lời mời vào lớp</h2>
      <p className="text-muted text-sm">
        Bạn chỉ tham gia lớp sau khi chấp nhận. Lời mời hết hạn sau 7 ngày (168 giờ).
      </p>
      {!state.tenantId && (
        <p role="alert">Bạn cần tư cách học sinh đang hoạt động để xem lời mời.</p>
      )}
      {state.loading && <p role="status">Đang tải lời mời…</p>}
      {state.error && (
        <p role="alert" className="bg-danger-soft text-danger rounded-md p-3">
          {state.error}
        </p>
      )}
      <p aria-live="polite" aria-atomic="true">
        {state.announcement}
      </p>
      {state.data && !state.data.items.length && <p>Không có lời mời còn hiệu lực.</p>}
      <ul className="space-y-3">
        {state.data?.items.map((item) => (
          <li
            key={item.id}
            className="border-line flex flex-wrap items-center justify-between gap-3 rounded-md border p-3"
          >
            <div className="wrap-break-word min-w-0">
              <h3 className="font-semibold">{item.classroomName}</h3>
              <p>{item.subject}</p>
              <p className="text-muted text-sm">
                Hết hạn:{" "}
                <time dateTime={item.expiresAt}>
                  {new Intl.DateTimeFormat("vi-VN", {
                    dateStyle: "short",
                    timeStyle: "short",
                    timeZone: "Asia/Ho_Chi_Minh",
                  }).format(new Date(item.expiresAt))}
                </time>
              </p>
            </div>
            <Button
              className="border-brand text-brand enabled:hover:bg-brand-soft w-full rounded-md border px-4 py-2 font-semibold disabled:opacity-50 sm:w-auto"
              disabled={state.busy}
              onClick={() => setSelected(item)}
            >
              Xem lời mời {item.classroomName}
            </Button>
          </li>
        ))}
      </ul>
      <div className="flex flex-wrap gap-3">
        <Button
          className="border-brand text-brand enabled:hover:bg-brand-soft w-full rounded-md border px-4 py-2 font-semibold disabled:opacity-50 sm:w-auto"
          disabled={state.loading || state.busy || !state.tenantId}
          onClick={state.reload}
        >
          Tải lại lời mời
        </Button>
        {(state.page > 0 || state.data?.hasNext) && (
          <>
            <Button
              className="border-line enabled:hover:bg-app rounded-md border px-4 py-2 font-semibold disabled:opacity-50"
              disabled={state.loading || state.busy || state.page === 0}
              onClick={() => state.setPage((value) => value - 1)}
            >
              Trang trước
            </Button>
            <Button
              className="border-line enabled:hover:bg-app rounded-md border px-4 py-2 font-semibold disabled:opacity-50"
              disabled={state.loading || state.busy || !state.data?.hasNext}
              onClick={() => state.setPage((value) => value + 1)}
            >
              Trang sau
            </Button>
          </>
        )}
      </div>
      {selected && (
        <ConfirmDialog
          title={`Tham gia lớp ${selected.classroomName}?`}
          description={`${selected.subject}. Xác nhận chấp nhận lời mời của giáo viên để tham gia lớp.`}
          confirmLabel="Chấp nhận lời mời"
          busy={state.busy}
          onCancel={() => setSelected(null)}
          onConfirm={() => {
            void state.accept(selected).then(() => setSelected(null));
          }}
        />
      )}
    </section>
  );
}
