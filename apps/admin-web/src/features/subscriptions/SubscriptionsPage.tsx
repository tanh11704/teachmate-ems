import { ApiError } from "@teachmate/api-client";
import { useEffect, useMemo, useState } from "react";
import { searchAccounts, type AccountTarget } from "../rbac/api";
import { SubscriptionActions } from "./SubscriptionActions";
import {
  subscriptionsApi,
  type SubscriptionDetail,
  type SubscriptionSummary,
  type WorkspaceSubscriptions,
} from "./api";

const statuses = {
  TRIAL: "Dùng thử",
  ACTIVE: "Đang dùng",
  PAUSED: "Tạm dừng",
  EXPIRED: "Hết hạn",
  CANCELLED: "Đã hủy",
};
const invoices = { PENDING: "Chờ thanh toán", PAID: "Đã thanh toán", VOID: "Đã hủy" };
const changes = {
  TRIAL_STARTED: "Bắt đầu dùng thử",
  ACTIVATED: "Kích hoạt",
  RENEWED: "Gia hạn",
  PAUSED: "Tạm dừng",
  RESUMED: "Tiếp tục",
  CANCELLED: "Hủy đăng ký",
  EXPIRED: "Hết hạn",
  PAYMENT_RECORDED: "Ghi nhận thanh toán",
  INVOICE_VOIDED: "Hủy hóa đơn",
};
const dates = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh",
  dateStyle: "medium",
  timeStyle: "short",
});
const time = (value: string) => dates.format(new Date(value));

export function SubscriptionsPage({ token }: { token: string }) {
  return <Browser key={token} token={token} />;
}

function Browser({ token }: { token: string }) {
  const api = useMemo(() => subscriptionsApi(token), [token]);
  const [email, setEmail] = useState("");
  const [query, setQuery] = useState<{ email: string }>();
  const [accounts, setAccounts] = useState<AccountTarget[]>();
  const [selected, setSelected] = useState<{ id: string }>();
  const [data, setData] = useState<WorkspaceSubscriptions>();
  const [error, setError] = useState<Error>();
  const [notice, setNotice] = useState("");
  useEffect(() => {
    if (!query) return;
    let active = true;
    searchAccounts(token, query.email).then(
      (value) => {
        if (active) setAccounts(value);
      },
      (cause: unknown) => {
        if (active)
          setError(cause instanceof Error ? cause : new Error("Không thể tìm tài khoản."));
      },
    );
    return () => {
      active = false;
    };
  }, [query, token]);
  useEffect(() => {
    if (!selected) return;
    let active = true;
    api.workspaceSubscriptions(selected.id).then(
      (value) => {
        if (active) setData(value);
      },
      (cause: unknown) => {
        if (active)
          setError(cause instanceof Error ? cause : new Error("Không thể tải đăng ký dịch vụ."));
      },
    );
    return () => {
      active = false;
    };
  }, [api, selected]);
  const neutral =
    error instanceof ApiError &&
    error.status === 422 &&
    error.code === "SUBSCRIPTION_NOT_APPLICABLE";
  return (
    <section className="grid gap-5">
      <h1 className="text-3xl font-bold">Đăng ký dịch vụ</h1>
      <form
        className="flex flex-wrap items-end gap-3"
        onSubmit={(event) => {
          event.preventDefault();
          setAccounts(undefined);
          setSelected(undefined);
          setData(undefined);
          setError(undefined);
          setNotice("");
          setQuery({ email: email.trim() });
        }}
      >
        <label className="grid gap-1">
          Email chủ tài khoản
          <input
            type="email"
            required
            value={email}
            placeholder="chu@example.test"
            onChange={(event) => setEmail(event.target.value)}
            className="border-line rounded-lg border p-2"
          />
        </label>
        <button
          disabled={Boolean(query && !accounts && !error)}
          className="bg-brand text-paper rounded-lg px-4 py-2"
        >
          Tìm tài khoản
        </button>
      </form>
      {query && !accounts && !error && <p role="status">Đang tìm tài khoản…</p>}
      {accounts && !accounts.some((account) => account.workspaces.length) && (
        <p>Không tìm thấy workspace.</p>
      )}
      {accounts?.map((account) => (
        <fieldset key={account.id} className="flex flex-wrap gap-2">
          <legend className="text-muted">{account.email}</legend>
          {account.workspaces.map((workspace) => (
            <button
              type="button"
              key={workspace.id}
              aria-pressed={selected?.id === workspace.id}
              className="border-line aria-pressed:bg-brand-soft rounded-lg border px-3 py-2"
              onClick={() => {
                setData(undefined);
                setError(undefined);
                setNotice("");
                setSelected({ id: workspace.id });
              }}
            >
              {workspace.name} — {workspace.roles.join(", ") || "Chưa có vai trò"}
            </button>
          ))}
        </fieldset>
      ))}
      {error && (
        <p role={neutral ? "status" : "alert"} className={neutral ? "text-muted" : "text-danger"}>
          {neutral
            ? "Workspace này là loại tài khoản/nền tảng, không áp dụng gói dịch vụ."
            : error.message}
        </p>
      )}
      {selected && !data && !error && <p role="status">Đang tải đăng ký dịch vụ…</p>}
      {notice && <p role="status">{notice}</p>}
      {data && data.workspace.id === selected?.id && (
        <>
          <SubscriptionActions
            key={`${data.workspace.id}:${data.open?.id}:${data.open?.revision}`}
            token={token}
            api={api}
            data={data}
            reload={(message = "") => {
              setNotice(message);
              setData(undefined);
              setError(undefined);
              setSelected({ id: data.workspace.id });
            }}
          />
          {data.open ? <Detail value={data.open} /> : <p>Chưa có đăng ký dịch vụ đang mở.</p>}
          <h2 className="text-xl font-bold">Các đăng ký trước</h2>
          {data.history
            .filter((item) => item.id !== data.open?.id)
            .map((item) => (
              <Summary key={item.id} value={item} />
            ))}
          {!data.history.some((item) => item.id !== data.open?.id) && <p>Chưa có đăng ký trước.</p>}
        </>
      )}
    </section>
  );
}

function Summary({ value }: { value: SubscriptionSummary }) {
  return (
    <article className="border-line bg-paper grid gap-2 rounded-xl border p-4">
      <h3 className="font-bold">
        {value.planName} ({value.planCode})
      </h3>
      <p>
        Trạng thái lưu: {statuses[value.status]} · Hiệu lực: {statuses[value.effectiveStatus]}
      </p>
      {value.status !== value.effectiveStatus && <p>Đã hết hạn</p>}
      <p>
        {time(value.termStartsAt)} – {time(value.termEndsAt)} (giờ Việt Nam)
      </p>
      <p>Revision: {value.revision}</p>
    </article>
  );
}

function Detail({ value }: { value: SubscriptionDetail }) {
  return (
    <section aria-label="Đăng ký đang mở" className="grid gap-3">
      <Summary value={value} />
      {value.invoices.some((invoice) => invoice.status === "PENDING") && (
        <p>Chưa xác nhận thanh toán</p>
      )}
      <h2 className="text-xl font-bold">Hóa đơn</h2>
      {!value.invoices.length && <p>Chưa có hóa đơn.</p>}
      {value.invoices.map((invoice) => (
        <article key={invoice.id} className="border-line rounded-lg border p-3">
          <p>
            {invoices[invoice.status]} · {time(invoice.period.startsAt)} –{" "}
            {time(invoice.period.endsAt)}
          </p>
          <p>
            {invoice.amountVnd === null
              ? "Chưa ghi số tiền"
              : new Intl.NumberFormat("vi-VN", { style: "currency", currency: "VND" }).format(
                  invoice.amountVnd,
                )}
          </p>
          {invoice.paymentReference && <p>Mã tham chiếu: {invoice.paymentReference}</p>}
          {invoice.note && <p>{invoice.note}</p>}
        </article>
      ))}
      <h2 className="text-xl font-bold">Lịch sử thay đổi</h2>
      {!value.changes.length && <p>Chưa có thay đổi.</p>}
      <ol className="grid gap-2">
        {value.changes.map((change) => (
          <li key={change.id}>
            {time(change.changedAt)} · {changes[change.changeType]} ·{" "}
            {change.fromStatus ? statuses[change.fromStatus] + " → " : ""}
            {statuses[change.toStatus]} — {change.reason}
          </li>
        ))}
      </ol>
    </section>
  );
}
