import { useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { Dialog } from "@teachmate/ui";
import { useSchoolGuardianInvitation } from "./useSchoolGuardianInvitation";
export function SchoolGuardianInviteDialog({
  session,
  tenantId,
  classroomId,
  enrollmentId,
  studentName,
  onClose,
}: {
  session: LoginSession;
  tenantId: string;
  classroomId: string;
  enrollmentId: string;
  studentName: string | null;
  onClose: () => void;
}) {
  const [email, setEmail] = useState("");
  const state = useSchoolGuardianInvitation(session, tenantId, classroomId, enrollmentId);
  return (
    <Dialog
      title="Mời phụ huynh"
      description={studentName || "Học sinh chưa cập nhật tên"}
      onClose={onClose}
      busy={state.busy}
    >
      {state.expiresAt ? (
        <p role="status" className="mt-4">
          Đã gửi mã xác nhận riêng tới email phụ huynh. Hết hạn lúc{" "}
          {new Date(state.expiresAt).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" })}.
        </p>
      ) : (
        <form
          className="mt-4 space-y-4"
          onSubmit={(e) => {
            e.preventDefault();
            void state.invite(email);
          }}
        >
          <label className="block">
            Email phụ huynh
            <input
              type="email"
              required
              maxLength={254}
              placeholder="phuhuynh@example.com"
              className="border-line focus:border-brand mt-2 w-full rounded-md border p-3"
              value={email}
              disabled={state.busy}
              aria-invalid={!!state.error}
              aria-describedby={state.error ? "school-invite-error" : undefined}
              onChange={(e) => setEmail(e.target.value)}
            />
          </label>
          <p className="text-muted text-sm">
            Mã xác nhận chỉ gửi tới email phụ huynh, không hiển thị cho người mời.
          </p>
          {state.error && (
            <p
              id="school-invite-error"
              role="alert"
              className="bg-danger-soft text-danger rounded-md p-3"
            >
              {state.error}
            </p>
          )}
          <button
            type="submit"
            disabled={state.busy}
            className="bg-brand focus-visible:outline-brand w-full rounded-md px-5 py-3 font-semibold text-white focus-visible:outline-2 enabled:hover:brightness-95 disabled:opacity-60 sm:w-auto"
          >
            {state.busy ? "Đang gửi…" : "Gửi lời mời"}
          </button>
        </form>
      )}
    </Dialog>
  );
}
