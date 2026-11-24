import { ApiError } from "@teachmate/api-client";
import { ConfirmDialog } from "@teachmate/ui";
import { AnimatePresence } from "framer-motion";
import { useEffect, useRef, useState } from "react";
import type { PaymentInput, SubscriptionInvoice, subscriptionsApi } from "./api";

type Props = { api: ReturnType<typeof subscriptionsApi>; reload: (notice?: string) => void };
const labels = { PENDING: "Chờ thanh toán", PAID: "Đã thanh toán", VOID: "Đã hủy" };
const fields = {
  paymentReference: "Mã tham chiếu",
  amountVnd: "Số tiền VND",
  note: "Ghi chú",
  reason: "Lý do",
};
const date = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh",
  dateStyle: "medium",
  timeStyle: "short",
});

export function InvoiceList({ invoices, ...props }: Props & { invoices: SubscriptionInvoice[] }) {
  return (
    <section aria-label="Hóa đơn" className="grid gap-3">
      <h2 className="text-xl font-bold">Hóa đơn</h2>
      {!invoices.length && <p>Chưa có hóa đơn.</p>}
      {invoices.map((invoice) => (
        <InvoiceRow key={invoice.id} invoice={invoice} {...props} />
      ))}
    </section>
  );
}
function InvoiceRow({ invoice, api, reload }: Props & { invoice: SubscriptionInvoice }) {
  const [mode, setMode] = useState<"payment" | "void">();
  const [pending, setPending] = useState<PaymentInput | { reason: string }>();
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<Error>();
  const locked = useRef(false);
  const alive = useRef(true);
  useEffect(() => {
    alive.current = true;
    return () => {
      alive.current = false;
    };
  }, []);
  async function confirm() {
    if (!pending || locked.current) return;
    locked.current = true;
    setSending(true);
    setError(undefined);
    try {
      if ("reason" in pending) await api.voidInvoice(invoice.subscriptionId, invoice.id, pending);
      else await api.recordPayment(invoice.subscriptionId, invoice.id, pending);
      if (alive.current) reload();
    } catch (cause: unknown) {
      if (alive.current) {
        if (
          cause instanceof ApiError &&
          cause.status === 409 &&
          cause.code === "INVOICE_TRANSITION_INVALID"
        )
          reload("Dữ liệu đã thay đổi, đã tải lại.");
        else setError(cause instanceof Error ? cause : new Error("Không thể cập nhật hóa đơn."));
      }
    } finally {
      if (alive.current) {
        locked.current = false;
        setSending(false);
        setPending(undefined);
      }
    }
  }
  return (
    <article className="border-line grid gap-2 rounded-lg border p-3">
      <p>
        {labels[invoice.status]} · {date.format(new Date(invoice.period.startsAt))} –{" "}
        {date.format(new Date(invoice.period.endsAt))}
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
      {invoice.status === "PENDING" && (
        <fieldset disabled={sending || Boolean(pending)} className="grid gap-2">
          <div className="flex flex-wrap gap-2">
            {(["payment", "void"] as const).map((type) => (
              <button
                type="button"
                key={type}
                className="text-brand underline"
                onClick={() => {
                  setMode(type);
                  setError(undefined);
                }}
              >
                {type === "payment" ? "Ghi nhận đã trả" : "Hủy hóa đơn"}
              </button>
            ))}
          </div>
          {mode && (
            <form
              key={mode}
              aria-label={mode === "payment" ? "Ghi nhận đã trả" : "Hủy hóa đơn"}
              className="grid max-w-lg gap-2"
              onSubmit={(event) => {
                event.preventDefault();
                if (locked.current || pending) return;
                const form = new FormData(event.currentTarget);
                const text = (name: string) => String(form.get(name) ?? "").trim();
                const required = text(mode === "payment" ? "paymentReference" : "reason");
                const amount = text("amountVnd") ? Number(text("amountVnd")) : undefined;
                if (
                  !required ||
                  required.length > (mode === "payment" ? 100 : 500) ||
                  text("note").length > 500 ||
                  (amount !== undefined && (!Number.isSafeInteger(amount) || amount < 0))
                ) {
                  setError(
                    new Error(
                      "Kiểm tra thông tin bắt buộc, độ dài và số tiền VND nguyên không âm.",
                    ),
                  );
                  return;
                }
                setError(undefined);
                setPending(
                  mode === "void"
                    ? { reason: required }
                    : {
                        paymentReference: required,
                        ...(amount === undefined ? {} : { amountVnd: amount }),
                        ...(text("note") ? { note: text("note") } : {}),
                      },
                );
              }}
            >
              {(mode === "payment"
                ? (["paymentReference", "amountVnd", "note"] as const)
                : (["reason"] as const)
              ).map((name) => (
                <label key={name} className="grid gap-1">
                  {fields[name]}
                  <input
                    name={name}
                    className="border-line bg-paper rounded-lg border p-2"
                    type={name === "amountVnd" ? "number" : "text"}
                    min={name === "amountVnd" ? 0 : undefined}
                    step={name === "amountVnd" ? 1 : undefined}
                    required={name === "reason" || name === "paymentReference"}
                    maxLength={name === "paymentReference" ? 100 : 500}
                  />
                </label>
              ))}
              <button className="bg-brand text-paper rounded-lg px-4 py-2">
                Tiếp tục xác nhận
              </button>
            </form>
          )}
        </fieldset>
      )}
      {error && (
        <div role="alert" className="text-danger">
          <p>{error.message}</p>
          {error instanceof ApiError &&
            error.fieldErrors.map((field) => (
              <p key={field.field}>
                {Object.entries(fields).find(([name]) => "/" + name === field.field)?.[1] ??
                  "Thông tin"}
                : {field.message}
              </p>
            ))}
        </div>
      )}
      <AnimatePresence>
        {pending && (
          <ConfirmDialog
            title={"reason" in pending ? "Hủy hóa đơn?" : "Ghi nhận đã trả?"}
            description="Xác nhận thông tin hóa đơn. Sau khi xử lý, hóa đơn chỉ được xem."
            busy={sending}
            warning={"reason" in pending}
            onCancel={() => setPending(undefined)}
            onConfirm={() => void confirm()}
          />
        )}
      </AnimatePresence>
    </article>
  );
}
