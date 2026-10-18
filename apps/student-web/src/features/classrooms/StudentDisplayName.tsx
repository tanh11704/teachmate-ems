import type { SyntheticEvent } from "react";
import type { LoginSession } from "@teachmate/auth";
import { useStudentDisplayName } from "./useStudentDisplayName";
export function StudentDisplayName({ session }: { session: LoginSession }) {
  const { busy, error, message, saveName } = useStudentDisplayName(session);
  function save(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    void saveName(String(new FormData(event.currentTarget).get("displayName") ?? ""));
  }
  return (
    <section className="border-line bg-paper rounded-xl border p-6">
      <h2 className="text-xl font-semibold">Tên của bạn trong lớp</h2>
      <p className="text-muted mt-2">
        Điền tên để giáo viên nhận ra bạn trong danh sách lớp. Tên này hiển thị ở tất cả lớp bạn
        tham gia.
      </p>
      {!session.user.displayName && <p role="status">Bạn chưa cập nhật tên hiển thị.</p>}
      <form className="mt-3 space-y-3" onSubmit={(event) => void save(event)}>
        <label className="block">
          Tên hiển thị
          <input
            name="displayName"
            required
            maxLength={100}
            defaultValue={session.user.displayName ?? ""}
            placeholder="Ví dụ: Nguyễn Minh An"
            autoComplete="name"
            disabled={busy}
            className="border-line mt-1 w-full rounded-md border p-2"
          />
        </label>
        <button
          type="submit"
          disabled={busy}
          className="bg-brand rounded-md px-3 py-2 text-white disabled:opacity-50"
        >
          {busy ? "Đang lưu…" : "Lưu tên"}
        </button>
      </form>
      {error && <p role="alert">{error}</p>}
      {message && <p role="status">{message}</p>}
    </section>
  );
}
