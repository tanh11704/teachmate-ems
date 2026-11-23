import { ApiError } from "@teachmate/api-client";
import { ConfirmDialog } from "@teachmate/ui";
import { AnimatePresence } from "framer-motion";
import { useEffect, useRef, useState } from "react";
import { plansApi, type PlanSummary } from "../plans/api";
import { type subscriptionsApi, type TransitionType, type WorkspaceSubscriptions } from "./api";

type Action = "TRIAL" | TransitionType;
type Input = { reason: string; planCode: string; termEndsAt?: string };
const labels: Record<Action, string> = {
  TRIAL: "Bắt đầu dùng thử",
  ACTIVATE: "Kích hoạt",
  RENEW: "Gia hạn",
  PAUSE: "Tạm dừng",
  RESUME: "Tiếp tục",
  CANCEL: "Hủy",
};
const fields: Record<string, string> = {
  "/reason": "Lý do",
  "/termEndsAt": "Ngày kết thúc",
  "/planCode": "Gói dịch vụ",
};
const inputClass = "border-line bg-paper rounded-lg border p-2";

export function SubscriptionActions({
  token,
  api,
  data,
  reload,
}: {
  token: string;
  api: ReturnType<typeof subscriptionsApi>;
  data: WorkspaceSubscriptions;
  reload: (notice?: string) => void;
}) {
  const fresh = !data.open || data.open.effectiveStatus === "EXPIRED";
  const actions: Action[] = fresh
    ? ["TRIAL", "ACTIVATE"]
    : data.open?.effectiveStatus === "TRIAL"
      ? ["ACTIVATE", "CANCEL"]
      : data.open?.effectiveStatus === "ACTIVE"
        ? ["RENEW", "PAUSE", "CANCEL"]
        : data.open?.effectiveStatus === "PAUSED"
          ? ["RESUME", "CANCEL"]
          : [];
  const [action, setAction] = useState<Action>();
  const [plans, setPlans] = useState<PlanSummary[]>();
  const [error, setError] = useState<Error>();
  const [pending, setPending] = useState<Input>();
  const [sending, setSending] = useState(false);
  const locked = useRef(false);
  const alive = useRef(true);
  useEffect(() => {
    alive.current = true;
    return () => {
      alive.current = false;
    };
  }, []);
  useEffect(() => {
    if (!fresh) return;
    let active = true;
    plansApi(token)
      .plans()
      .then(
        (value) => {
          if (active) setPlans(value);
        },
        (cause: unknown) => {
          if (active)
            setError(cause instanceof Error ? cause : new Error("Không thể tải gói dịch vụ."));
        },
      );
    return () => {
      active = false;
    };
  }, [token, fresh]);
  async function save(input: Input) {
    if (locked.current || !action) return;
    locked.current = true;
    setSending(true);
    setError(undefined);
    try {
      if (fresh && (action === "TRIAL" || action === "ACTIVATE"))
        await api.start(data.workspace.id, { ...input, action });
      else if (data.open && action !== "TRIAL") {
        const { reason, termEndsAt } = input;
        await api.transition(data.open.id, {
          type: action,
          expectedRevision: data.open.revision,
          reason,
          ...(termEndsAt ? { termEndsAt } : {}),
        });
      }
      if (alive.current) reload();
    } catch (cause: unknown) {
      if (alive.current) {
        if (
          cause instanceof ApiError &&
          cause.status === 409 &&
          [
            "SUBSCRIPTION_REVISION_CONFLICT",
            "SUBSCRIPTION_TRANSITION_INVALID",
            "SUBSCRIPTION_ALREADY_OPEN",
          ].includes(cause.code)
        )
          reload("Dữ liệu đã thay đổi, đã tải lại.");
        else
          setError(
            cause instanceof Error ? cause : new Error("Không thể cập nhật đăng ký dịch vụ."),
          );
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
    <section aria-label="Thao tác đăng ký" className="grid gap-3">
      <div className="flex flex-wrap gap-2">
        {actions.map((type) => (
          <button
            type="button"
            key={type}
            disabled={sending || Boolean(pending)}
            className="border-line rounded-lg border px-3 py-2"
            onClick={() => {
              setAction(type);
              setError(undefined);
            }}
          >
            {labels[type]}
          </button>
        ))}
      </div>
      {fresh && !plans && !error && <p role="status">Đang tải gói dịch vụ…</p>}
      {action && (
        <form
          key={action}
          aria-label={labels[action]}
          className="grid max-w-lg gap-3"
          onSubmit={(event) => {
            event.preventDefault();
            if (locked.current || pending) return;
            const form = new FormData(event.currentTarget);
            const reason = String(form.get("reason") ?? "").trim();
            if (!reason || reason.length > 500) {
              setError(new Error("Lý do phải có từ 1 đến 500 ký tự."));
              return;
            }
            const end = String(form.get("termEndsAt") ?? "");
            const date = end ? new Date(`${end}+07:00`) : undefined;
            if (
              (end && !Number.isFinite(date?.getTime())) ||
              (!end && ["ACTIVATE", "RENEW"].includes(action))
            ) {
              setError(new Error("Chọn ngày kết thúc theo giờ Việt Nam."));
              return;
            }
            const input: Input = {
              reason,
              planCode: String(form.get("planCode") ?? ""),
              ...(date ? { termEndsAt: date.toISOString() } : {}),
            };
            if (fresh && !input.planCode) {
              setError(new Error("Vui lòng chọn gói dịch vụ."));
              return;
            }
            if (action === "CANCEL") setPending(input);
            else void save(input);
          }}
        >
          <fieldset disabled={sending || Boolean(pending)} className="grid gap-3">
            <legend className="font-bold">{labels[action]}</legend>
            {fresh && (
              <label className="grid gap-1">
                Gói dịch vụ
                <select name="planCode" required className={inputClass}>
                  <option value="">Chọn gói</option>
                  {plans
                    ?.filter((plan) =>
                      data.workspace.kind === "PERSONAL"
                        ? plan.audience === "TEACHER"
                        : plan.audience === "CENTER" || plan.audience === "ENTERPRISE",
                    )
                    .map((plan) => (
                      <option key={plan.code} value={plan.code}>
                        {plan.name}
                      </option>
                    ))}
                </select>
              </label>
            )}
            {["TRIAL", "ACTIVATE", "RENEW"].includes(action) && (
              <label className="grid gap-1">
                Ngày kết thúc (giờ Việt Nam){action === "TRIAL" && " — để trống: 30 ngày"}
                <input
                  name="termEndsAt"
                  type="datetime-local"
                  required={action !== "TRIAL"}
                  className={inputClass}
                />
              </label>
            )}
            <label className="grid gap-1">
              Lý do
              <input name="reason" required maxLength={500} className={inputClass} />
            </label>
            <button className="bg-brand text-paper rounded-lg px-4 py-2" disabled={fresh && !plans}>
              {sending ? "Đang gửi…" : "Lưu"}
            </button>
          </fieldset>
        </form>
      )}
      {error && (
        <div role="alert" className="text-danger">
          <p>{error.message}</p>
          {error instanceof ApiError &&
            error.fieldErrors.map((field) => (
              <p key={field.field}>
                {fields[field.field] ?? "Thông tin"}: {field.message}
              </p>
            ))}
        </div>
      )}
      <AnimatePresence>
        {pending && (
          <ConfirmDialog
            title="Hủy đăng ký dịch vụ?"
            description="Đăng ký sẽ kết thúc; dữ liệu và lịch sử vẫn được giữ lại."
            confirmLabel="Xác nhận hủy"
            warning
            busy={sending}
            onCancel={() => setPending(undefined)}
            onConfirm={() => void save(pending)}
          />
        )}
      </AnimatePresence>
    </section>
  );
}
