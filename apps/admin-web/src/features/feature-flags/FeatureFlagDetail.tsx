import { ApiError } from "@teachmate/api-client";
import { Dialog } from "@teachmate/ui";
import { AnimatePresence } from "framer-motion";
import { useEffect, useRef, useState, type FormEvent, type ReactNode } from "react";
import {
  flagEnvironments,
  type ChangePage,
  type FeatureFlagDetail as Detail,
  type FeatureFlagsApi,
  type FlagEnvironment,
  type FlagEvaluation,
  type FlagState,
} from "./api";
import { IconBuilding, IconHistory, IconSearch, IconServer } from "./icons";
import {
  badge,
  changeTypeLabels,
  describeValue,
  environmentLabels,
  fieldClass,
  offBadge,
  onBadge,
  primaryButton,
  secondaryButton,
  sourceLabels,
  uuidPattern,
  vietnamTime,
} from "./labels";

type PendingChange = { environment: FlagEnvironment; tenantId: string | null; state: FlagState };
const stateLabels: Record<FlagState, string> = { ON: "BẬT", OFF: "TẮT", INHERIT: "Kế thừa" };
const conflictMessage = "Cờ đã được người khác thay đổi, đã tải lại dữ liệu mới nhất.";

function Section({
  title,
  icon,
  children,
}: {
  title: string;
  icon: ReactNode;
  children: ReactNode;
}) {
  return (
    <section className="border-line bg-paper grid min-w-0 gap-3 rounded-xl border p-4">
      <h3 className="flex items-center gap-2 font-bold">
        <span className="text-brand">{icon}</span>
        {title}
      </h3>
      {children}
    </section>
  );
}

function StateBadge({ enabled }: { enabled: boolean }) {
  return (
    <span className={`${badge} ${enabled ? onBadge : offBadge}`}>{enabled ? "BẬT" : "TẮT"}</span>
  );
}

export function FeatureFlagDetail({
  api,
  flagKey,
  onClose,
  onSaved,
}: {
  api: FeatureFlagsApi;
  flagKey: string;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [detail, setDetail] = useState<Detail>();
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const [notice, setNotice] = useState("");
  const [pending, setPending] = useState<PendingChange>();
  const [historyVersion, setHistoryVersion] = useState(0);
  const [tenant, setTenant] = useState({
    id: "",
    environment: "" as FlagEnvironment | "",
    state: "ON" as FlagState,
  });
  const [tenantError, setTenantError] = useState("");
  const alive = useRef(true);

  useEffect(() => {
    alive.current = true;
    return () => {
      alive.current = false;
    };
  }, []);

  useEffect(() => {
    let active = true;
    setDetail(undefined);
    setError("");
    api.get(flagKey).then(
      (value) => {
        if (active) setDetail(value);
      },
      (failure: unknown) => {
        if (active)
          setError(failure instanceof ApiError ? failure.message : "Không thể tải chi tiết cờ.");
      },
    );
    return () => {
      active = false;
    };
  }, [api, flagKey, attempt]);

  const environmentRule = (environment: FlagEnvironment) =>
    detail?.rules.find((rule) => rule.environment === environment && rule.tenantId === null);
  const tenantRules = (detail?.rules ?? []).filter((rule) => rule.tenantId !== null);
  const current = detail?.currentEnvironment ?? null;

  function addTenantRule(event: FormEvent) {
    event.preventDefault();
    const id = tenant.id.trim();
    if (!uuidPattern.test(id)) return setTenantError("Mã tenant phải là UUID hợp lệ.");
    if (!tenant.environment) return setTenantError("Chọn môi trường cho quy tắc tenant.");
    setTenantError("");
    setPending({
      environment: tenant.environment,
      tenantId: id.toLowerCase(),
      state: tenant.state,
    });
  }

  return (
    <Dialog title={detail?.name ?? flagKey} onClose={onClose} panel>
      <div className="grid min-w-0 gap-4">
        <p className="text-muted flex flex-wrap items-center gap-2 text-sm">
          <code className="bg-app text-ink break-all rounded px-2 py-0.5 font-mono">{flagKey}</code>
          {detail && <span>Phiên bản {detail.revision}</span>}
        </p>
        {detail?.description && (
          <p className="whitespace-pre-line break-words">{detail.description}</p>
        )}
        {notice && (
          <p role="status" className="bg-brand-soft rounded-md p-3 text-sm">
            {notice}
          </p>
        )}
        {error ? (
          <div role="alert" className="bg-danger-soft text-danger grid gap-2 rounded-md p-3">
            <p>{error}</p>
            <button
              type="button"
              className="action-link justify-self-start"
              onClick={() => setAttempt((v) => v + 1)}
            >
              Tải lại chi tiết
            </button>
          </div>
        ) : !detail ? (
          <p role="status" className="text-muted">
            Đang tải chi tiết cờ…
          </p>
        ) : (
          <>
            <Section title="Theo môi trường" icon={<IconServer />}>
              <p className="text-muted text-sm">
                Quy tắc môi trường áp dụng cho mọi tenant. “Kế thừa” nghĩa là không có quy tắc — cờ
                TẮT.
              </p>
              <ul className="grid gap-2">
                {flagEnvironments.map((environment) => {
                  const rule = environmentRule(environment);
                  const state: FlagState = rule ? (rule.enabled ? "ON" : "OFF") : "INHERIT";
                  return (
                    <li
                      key={environment}
                      className={`flex min-w-0 flex-wrap items-center justify-between gap-3 rounded-lg border p-3 ${environment === current ? "border-brand bg-brand-soft/50" : "border-line"}`}
                    >
                      <span className="flex min-w-0 flex-wrap items-center gap-2 font-semibold">
                        {environmentLabels[environment]}
                        {environment === current && (
                          <span className={`${badge} bg-brand text-white`}>Đang chạy</span>
                        )}
                      </span>
                      <StateControl
                        label={`Trạng thái ở ${environmentLabels[environment]}`}
                        value={state}
                        onChange={(next) =>
                          setPending({ environment, tenantId: null, state: next })
                        }
                      />
                    </li>
                  );
                })}
              </ul>
            </Section>

            <Section title="Theo tenant" icon={<IconBuilding />}>
              <p className="text-muted text-sm">Quy tắc tenant ưu tiên hơn quy tắc môi trường.</p>
              {tenantRules.length ? (
                <ul className="grid gap-2">
                  {tenantRules.map((rule) => (
                    <li
                      key={`${rule.environment}:${rule.tenantId}`}
                      className="border-line grid min-w-0 gap-2 rounded-lg border p-3 sm:grid-cols-[1fr_auto] sm:items-center"
                    >
                      <span className="grid min-w-0 gap-1">
                        <code className="min-w-0 break-all font-mono text-xs">{rule.tenantId}</code>
                        <span className="flex flex-wrap items-center gap-2 text-sm">
                          {environmentLabels[rule.environment]}{" "}
                          <StateBadge enabled={rule.enabled} />
                        </span>
                      </span>
                      <span className="flex flex-wrap gap-2">
                        <button
                          type="button"
                          className={`${secondaryButton} px-3 py-1.5 text-sm`}
                          onClick={() =>
                            setPending({
                              environment: rule.environment,
                              tenantId: rule.tenantId,
                              state: rule.enabled ? "OFF" : "ON",
                            })
                          }
                        >
                          {rule.enabled ? "Chuyển TẮT" : "Chuyển BẬT"}
                        </button>
                        <button
                          type="button"
                          className={`${secondaryButton} px-3 py-1.5 text-sm`}
                          onClick={() =>
                            setPending({
                              environment: rule.environment,
                              tenantId: rule.tenantId,
                              state: "INHERIT",
                            })
                          }
                        >
                          Bỏ quy tắc
                        </button>
                      </span>
                    </li>
                  ))}
                </ul>
              ) : (
                <p className="text-muted text-sm">Chưa có quy tắc riêng cho tenant nào.</p>
              )}
              <form
                noValidate
                className="grid min-w-0 gap-3 sm:grid-cols-2"
                onSubmit={addTenantRule}
              >
                <label className="grid min-w-0 gap-1 sm:col-span-2">
                  <span className="text-sm font-semibold">Mã tenant (UUID)</span>
                  <input
                    name="tenantId"
                    className={`${fieldClass} font-mono`}
                    value={tenant.id}
                    autoComplete="off"
                    spellCheck={false}
                    aria-invalid={tenantError ? true : undefined}
                    onChange={(event) =>
                      setTenant((value) => ({ ...value, id: event.target.value }))
                    }
                  />
                </label>
                <label className="grid min-w-0 gap-1">
                  <span className="text-sm font-semibold">Môi trường</span>
                  <select
                    name="tenantEnvironment"
                    className={fieldClass}
                    value={tenant.environment}
                    onChange={(event) =>
                      setTenant((value) => ({
                        ...value,
                        environment: event.target.value as FlagEnvironment,
                      }))
                    }
                  >
                    <option value="" disabled>
                      Chọn môi trường
                    </option>
                    {flagEnvironments.map((environment) => (
                      <option key={environment} value={environment}>
                        {environmentLabels[environment]}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="grid min-w-0 gap-1">
                  <span className="text-sm font-semibold">Trạng thái</span>
                  <select
                    name="tenantState"
                    className={fieldClass}
                    value={tenant.state}
                    onChange={(event) =>
                      setTenant((value) => ({ ...value, state: event.target.value as FlagState }))
                    }
                  >
                    <option value="ON">BẬT</option>
                    <option value="OFF">TẮT</option>
                  </select>
                </label>
                {tenantError && (
                  <p role="alert" className="text-danger text-sm sm:col-span-2">
                    {tenantError}
                  </p>
                )}
                <button
                  type="submit"
                  className={`${primaryButton} sm:col-span-2 sm:justify-self-start`}
                >
                  Thêm quy tắc tenant
                </button>
              </form>
            </Section>

            <EvaluationSection api={api} flagKey={flagKey} />
            <HistorySection api={api} flagKey={flagKey} version={historyVersion} />
          </>
        )}
      </div>
      <AnimatePresence>
        {pending && detail && (
          <ReasonDialog
            key="reason"
            change={pending}
            onCancel={() => setPending(undefined)}
            onSubmit={async (reason) => {
              try {
                const updated = await api.setRule(flagKey, {
                  expectedRevision: detail.revision,
                  environment: pending.environment,
                  ...(pending.tenantId ? { tenantId: pending.tenantId } : {}),
                  state: pending.state,
                  reason,
                });
                if (!alive.current) return;
                setPending(undefined);
                setDetail(updated);
                setNotice("Đã cập nhật quy tắc. Thay đổi có hiệu lực ngay.");
                if (pending.tenantId) setTenant((value) => ({ ...value, id: "" }));
                setHistoryVersion((value) => value + 1);
                onSaved();
                return undefined;
              } catch (cause: unknown) {
                if (cause instanceof ApiError && cause.code === "FEATURE_FLAG_CONFLICT") {
                  if (!alive.current) return;
                  setPending(undefined);
                  setNotice(conflictMessage);
                  setAttempt((value) => value + 1);
                  setHistoryVersion((value) => value + 1);
                  onSaved();
                  return undefined;
                }
                return cause instanceof ApiError ? cause.message : "Không thể cập nhật quy tắc.";
              }
            }}
          />
        )}
      </AnimatePresence>
    </Dialog>
  );
}

function StateControl({
  label,
  value,
  onChange,
}: {
  label: string;
  value: FlagState;
  onChange: (state: FlagState) => void;
}) {
  const options: FlagState[] = ["ON", "OFF", "INHERIT"];
  return (
    <div
      role="radiogroup"
      aria-label={label}
      className="border-line bg-app inline-flex rounded-lg border p-0.5"
    >
      {options.map((option) => (
        <label key={option} className="relative">
          <input
            type="radio"
            className="peer sr-only"
            name={label}
            value={option}
            checked={value === option}
            onChange={() => onChange(option)}
          />
          <span
            className={`peer-focus-visible:outline-brand block cursor-pointer rounded-md px-3 py-1.5 text-xs font-bold peer-focus-visible:outline-2 peer-focus-visible:outline-offset-1 ${
              value === option
                ? option === "ON"
                  ? "bg-success text-white"
                  : option === "OFF"
                    ? "bg-ink text-white"
                    : "bg-paper text-ink shadow-sm"
                : "text-muted hover:text-ink hover:bg-paper/70"
            }`}
          >
            {stateLabels[option]}
          </span>
        </label>
      ))}
    </div>
  );
}

function ReasonDialog({
  change,
  onCancel,
  onSubmit,
}: {
  change: PendingChange;
  onCancel: () => void;
  onSubmit: (reason: string) => Promise<string | undefined>;
}) {
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState("");
  const locked = useRef(false);
  const warning = change.state === "ON" && change.environment === "PRODUCTION";
  const scope = change.tenantId ? `tenant ${change.tenantId}` : "toàn môi trường";
  async function confirm() {
    if (locked.current || !reason.trim()) return;
    locked.current = true;
    setBusy(true);
    setFailure("");
    const message = await onSubmit(reason.trim());
    locked.current = false;
    if (message !== undefined) {
      setFailure(message);
      setBusy(false);
    }
  }
  return (
    <Dialog
      title="Xác nhận thay đổi cờ"
      description={`${environmentLabels[change.environment]} · ${scope} → ${stateLabels[change.state]}`}
      onClose={onCancel}
      busy={busy}
    >
      <div className="mt-4 grid min-w-0 gap-3">
        {warning && (
          <p className="bg-danger-soft text-danger rounded-md p-3 text-sm font-semibold">
            Bạn đang BẬT cờ ở môi trường Production.
          </p>
        )}
        <label className="grid min-w-0 gap-1">
          <span className="text-sm font-semibold">Lý do</span>
          <textarea
            name="reason"
            rows={3}
            maxLength={500}
            className={fieldClass}
            value={reason}
            disabled={busy}
            onChange={(event) => setReason(event.target.value)}
          />
          <span className="text-muted text-xs">Bắt buộc — được lưu vào lịch sử thay đổi.</span>
        </label>
        {failure && (
          <p role="alert" className="bg-danger-soft text-danger rounded-md p-2 text-sm">
            {failure}
          </p>
        )}
      </div>
      <div className="mt-6 flex flex-wrap justify-end gap-3">
        <button type="button" disabled={busy} onClick={onCancel} className={secondaryButton}>
          Hủy
        </button>
        <button
          type="button"
          disabled={busy || !reason.trim()}
          onClick={() => void confirm()}
          className={
            warning
              ? "bg-danger-soft text-danger enabled:hover:bg-danger cursor-pointer rounded-md px-4 py-2 font-semibold enabled:hover:text-white disabled:opacity-50"
              : primaryButton
          }
        >
          {busy ? "Đang lưu…" : "Xác nhận"}
        </button>
      </div>
    </Dialog>
  );
}

function EvaluationSection({ api, flagKey }: { api: FeatureFlagsApi; flagKey: string }) {
  const [tenantId, setTenantId] = useState("");
  const [result, setResult] = useState<FlagEvaluation>();
  const [failure, setFailure] = useState("");
  const [busy, setBusy] = useState(false);
  async function check(event: FormEvent) {
    event.preventDefault();
    const id = tenantId.trim();
    if (id && !uuidPattern.test(id)) return setFailure("Mã tenant phải là UUID hợp lệ.");
    setBusy(true);
    setFailure("");
    setResult(undefined);
    try {
      setResult(await api.evaluate(flagKey, id || undefined));
    } catch (cause: unknown) {
      setFailure(cause instanceof ApiError ? cause.message : "Không thể kiểm tra cờ.");
    } finally {
      setBusy(false);
    }
  }
  return (
    <Section title="Kiểm tra kết quả" icon={<IconSearch />}>
      <p className="text-muted text-sm">
        Xem cờ đang BẬT hay TẮT ở môi trường đang chạy cho một tenant.
      </p>
      <form
        noValidate
        className="grid min-w-0 gap-3 sm:grid-cols-[1fr_auto] sm:items-end"
        onSubmit={(e) => void check(e)}
      >
        <label className="grid min-w-0 gap-1">
          <span className="text-sm font-semibold">Mã tenant (không bắt buộc)</span>
          <input
            name="evaluationTenantId"
            className={`${fieldClass} font-mono`}
            value={tenantId}
            autoComplete="off"
            spellCheck={false}
            onChange={(event) => setTenantId(event.target.value)}
          />
        </label>
        <button type="submit" disabled={busy} className={secondaryButton}>
          <IconSearch />
          {busy ? "Đang kiểm tra…" : "Kiểm tra"}
        </button>
      </form>
      {failure && (
        <p role="alert" className="text-danger text-sm">
          {failure}
        </p>
      )}
      {result && (
        <p
          role="status"
          className="bg-app flex flex-wrap items-center gap-2 rounded-md p-3 text-sm"
        >
          Kết quả: <StateBadge enabled={result.enabled} />
          <span
            className={`${badge} ${result.source === "FAIL_SAFE" ? "bg-danger-soft text-danger" : "bg-brand-soft text-brand"}`}
          >
            {sourceLabels[result.source]}
          </span>
          {result.environment && (
            <span className="text-muted">· {environmentLabels[result.environment]}</span>
          )}
        </p>
      )}
    </Section>
  );
}

function HistorySection({
  api,
  flagKey,
  version,
}: {
  api: FeatureFlagsApi;
  flagKey: string;
  version: number;
}) {
  const [page, setPage] = useState<ChangePage>();
  const [failure, setFailure] = useState("");
  const [attempt, setAttempt] = useState(0);
  const [loadingMore, setLoadingMore] = useState(false);
  useEffect(() => {
    let active = true;
    setPage(undefined);
    setFailure("");
    api.changes({ flagKey, limit: 10 }).then(
      (value) => {
        if (active) setPage(value);
      },
      (cause: unknown) => {
        if (active)
          setFailure(cause instanceof ApiError ? cause.message : "Không thể tải lịch sử.");
      },
    );
    return () => {
      active = false;
    };
  }, [api, flagKey, version, attempt]);
  async function more() {
    if (!page?.nextCursor || loadingMore) return;
    setLoadingMore(true);
    try {
      const next = await api.changes({ flagKey, limit: 10, cursor: page.nextCursor });
      setPage((value) => (value ? { ...next, items: [...value.items, ...next.items] } : next));
    } catch (cause: unknown) {
      setFailure(cause instanceof ApiError ? cause.message : "Không thể tải thêm lịch sử.");
    } finally {
      setLoadingMore(false);
    }
  }
  return (
    <Section title="Lịch sử thay đổi" icon={<IconHistory />}>
      {failure && (
        <div role="alert" className="text-danger grid gap-1 text-sm">
          <p>{failure}</p>
          <button
            type="button"
            className="action-link justify-self-start"
            onClick={() => setAttempt((v) => v + 1)}
          >
            Tải lại lịch sử
          </button>
        </div>
      )}
      {!page ? (
        !failure && <p className="text-muted text-sm">Đang tải lịch sử…</p>
      ) : !page.items.length ? (
        <p className="text-muted text-sm">Chưa có thay đổi.</p>
      ) : (
        <ol className="grid gap-2" aria-label="Lịch sử thay đổi">
          {page.items.map((item) => (
            <li
              key={item.id}
              className="border-line grid min-w-0 gap-1 rounded-lg border p-3 text-sm"
            >
              <span className="flex flex-wrap items-center gap-2">
                <strong>{changeTypeLabels[item.changeType]}</strong>
                {item.environment && (
                  <span className={`${badge} bg-app text-ink`}>
                    {environmentLabels[item.environment]}
                  </span>
                )}
                <time className="text-muted" dateTime={item.changedAt}>
                  {vietnamTime.format(new Date(item.changedAt))}
                </time>
              </span>
              {item.tenantId && (
                <span className="text-muted min-w-0 break-all">
                  Tenant <code className="font-mono">{item.tenantId}</code>
                </span>
              )}
              <span>
                {item.changeType === "FLAG_CREATED"
                  ? `Trạng thái ban đầu: ${describeValue(item.newValue)}`
                  : `${describeValue(item.previousValue)} → ${describeValue(item.newValue)}`}
              </span>
              <span className="whitespace-pre-line break-words">Lý do: {item.reason}</span>
              <span className="text-muted min-w-0 break-all text-xs">
                Người thay đổi: <code className="font-mono">{item.actorAccountId}</code>
              </span>
            </li>
          ))}
        </ol>
      )}
      {page?.hasMore && (
        <button
          type="button"
          disabled={loadingMore}
          className={`${secondaryButton} justify-self-start`}
          onClick={() => void more()}
        >
          {loadingMore ? "Đang tải…" : "Tải thêm"}
        </button>
      )}
    </Section>
  );
}
