import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { useAuthSession } from "@teachmate/auth/react";
import { useAcceptGuardianInvitation } from "./useAcceptGuardianInvitation";
// Invitation secrets stay in component memory. A fresh email/code is needed after sign-in.
export function AcceptGuardianInvitation() {
  const session = useAuthSession()?.session ?? null;
  const [secret, setSecret] = useState(
    () => new URLSearchParams(window.location.search).get("token") ?? "",
  );
  const state = useAcceptGuardianInvitation(session);
  useEffect(() => {
    const url = new URL(window.location.href);
    url.searchParams.delete("token");
    window.history.replaceState(window.history.state, "", url.pathname + url.search + url.hash);
  }, []);
  if (!session)
    return (
      <section className="mx-auto w-full max-w-3xl space-y-4 p-6">
        <h1 className="text-2xl font-bold">Xác nhận liên kết con</h1>
        <p>
          Vui lòng đăng nhập bằng email đã nhận lời mời, sau đó mở lại email hoặc nhập mã xác nhận.
        </p>
        <Link className="action-link text-brand" to="/login">
          Đăng nhập
        </Link>
      </section>
    );
  if (!state.allowed) return <p>Bạn không có quyền phụ huynh để xác nhận liên kết.</p>;
  return (
    <section className="mx-auto w-full max-w-3xl space-y-5 p-6">
      <Link className="action-link text-brand" to="/">
        Con đã liên kết
      </Link>
      <h1 className="text-3xl font-bold">Xác nhận liên kết con</h1>
      {state.child ? (
        <div role="status">
          <p>Đã liên kết với {state.child.studentDisplayName || "học sinh chưa cập nhật tên"}.</p>
          <Link className="action-link text-brand mt-4 inline-block" to="/">
            Xem con đã liên kết
          </Link>
        </div>
      ) : (
        <form
          className="border-line bg-paper rounded-xl border p-5 sm:p-6"
          onSubmit={(e) => {
            e.preventDefault();
            void state.accept(secret.trim()).then((ok) => {
              if (ok) setSecret("");
            });
          }}
        >
          <p className="text-muted mb-4">
            Chỉ xác nhận nếu đây là con của bạn. Mã xác nhận được gửi riêng tới email phụ huynh.
          </p>
          <label className="block">
            Mã liên kết
            <input
              type="text"
              name="secret"
              required
              maxLength={128}
              autoComplete="off"
              placeholder="ABCD-EFGH"
              className="border-line focus:border-brand mt-2 w-full rounded-md border p-3"
              value={secret}
              disabled={state.busy}
              aria-invalid={!!state.error}
              aria-describedby={state.error ? "accept-error" : undefined}
              onChange={(e) => setSecret(e.target.value)}
            />
          </label>
          {state.error && (
            <p
              id="accept-error"
              role="alert"
              className="bg-danger-soft text-danger mt-3 rounded-md p-3"
            >
              {state.error}
            </p>
          )}
          <button
            className="bg-brand focus-visible:outline-brand mt-5 w-full rounded-md px-5 py-3 font-semibold text-white focus-visible:outline-2 enabled:hover:brightness-95 disabled:opacity-60 sm:w-auto"
            type="submit"
            disabled={state.busy || !secret.trim()}
          >
            {state.busy ? "Đang xác nhận…" : "Xác nhận liên kết"}
          </button>
        </form>
      )}
    </section>
  );
}
