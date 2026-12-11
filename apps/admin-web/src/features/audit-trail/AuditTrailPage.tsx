import { useEffect, useRef, useState, type ComponentProps } from "react";
import { useSearchParams } from "react-router-dom";
import { platformAdminApi, type AdminTenantSummary } from "../platform-admin/api";
import { minimumQueryLength } from "../platform-admin/usePlatformAdmin";
import type { AuditTimelineItem } from "./api";
import {
  changedFields,
  dayStart,
  deliveryNames,
  formatDate,
  formatValue,
  messageOf,
  nextDayStart,
  sourceNames,
} from "./presentation";
import { useAuditTrail } from "./useAuditTrail";

const fieldClass =
  "border-line bg-paper focus-visible:outline-brand w-full rounded-xl border px-3 py-2 focus-visible:outline-2 focus-visible:outline-offset-2";
const buttonClass =
  "border-line enabled:hover:bg-app focus-visible:outline-brand rounded-xl border px-3 py-2 text-sm font-semibold focus-visible:outline-2 disabled:opacity-40";
const keyRequired = "Hãy nhập mã truy vết, mã đối tượng hoặc chọn tenant để tra cứu.";
const fields = [
  { name: "correlationId", label: "Mã truy vết", placeholder: "it-ref.6f1c…" },
  { name: "targetId", label: "Mã đối tượng", placeholder: "ID hoặc mã đối tượng" },
  { name: "from", label: "Từ ngày", type: "date" },
  { name: "to", label: "Đến ngày", type: "date" },
] as const;

export function AuditTrailPage({ token }: { token: string }) {
  const [params, setParams] = useSearchParams();
  const form = useRef<HTMLFormElement>(null);
  const [tenant, setTenant] = useState<AdminTenantSummary | null>(null);
  const [missingKeyAt, setMissingKeyAt] = useState<string | null>(null);
  const filter = {
    correlationId: params.get("correlationId")?.trim(),
    targetId: params.get("targetId")?.trim(),
    tenantId: params.get("tenantId")?.trim(),
    from: dayStart(params.get("from")?.trim() ?? ""),
    to: nextDayStart(params.get("to")?.trim() ?? ""),
  };
  const audit = useAuditTrail(token, filter);
  const invalidFilter = Object.keys(audit.fieldErrors).some((field) => field !== "/cursor");
  const formError = missingKeyAt === params.toString() ? keyRequired : audit.fieldErrors["/filter"];
  const tenantLabel = tenant && tenant.id === filter.tenantId ? tenant.name : filter.tenantId;
  const timelineError = audit.error || audit.fieldErrors["/cursor"];
  const canExport = !audit.idle && !audit.loading && !audit.forbidden && !invalidFilter;
  const empty = !audit.loading && !timelineError && !invalidFilter && !audit.items.length;

  function submit(tenantId: string | null) {
    if (!form.current) return;
    const next = new URLSearchParams();
    const data = new FormData(form.current);
    for (const { name } of fields) {
      const value = String(data.get(name) ?? "").trim();
      if (value) next.set(name, value);
    }
    if (tenantId) next.set("tenantId", tenantId.trim());
    const hasLookupKey = ["correlationId", "targetId", "tenantId"].some((key) => next.has(key));
    if (tenantId !== null && !hasLookupKey) {
      setMissingKeyAt(params.toString());
      return;
    }
    setMissingKeyAt(null);
    setParams(next);
  }

  function pivot(correlationId: string) {
    setParams({ ...Object.fromEntries(params), correlationId: correlationId.trim() });
  }

  async function download() {
    const file = await audit.exportCsv();
    if (!file) return;
    const url = URL.createObjectURL(file.blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = file.filename;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  return (
    <section className="mx-auto grid max-w-6xl gap-5">
      <header>
        <p className="text-brand text-sm font-semibold">Platform</p>
        <h1 className="font-display text-3xl font-bold">Truy vết hệ thống</h1>
        <p className="text-muted mt-2">
          Theo dõi một thao tác quản trị từ người thực hiện đến trạng thái gửi sự kiện. Dữ liệu chỉ
          đọc.
        </p>
      </header>
      <form
        key={params.toString()}
        ref={form}
        className="border-line bg-paper grid gap-4 rounded-2xl border p-5"
        onSubmit={(event) => {
          event.preventDefault();
          submit(filter.tenantId ?? "");
        }}
      >
        <div className="grid gap-3 sm:grid-cols-2">
          {fields.map(({ name, ...field }) => (
            <Field
              key={name}
              {...field}
              name={name}
              error={audit.fieldErrors[`/${name}`]}
              defaultValue={params.get(name)?.trim() ?? ""}
            />
          ))}
          <TenantPicker
            token={token}
            error={audit.fieldErrors["/tenantId"]}
            label={tenantLabel}
            select={(item) => {
              if (item) setTenant(item);
              submit(item?.id ?? null);
            }}
          />
        </div>
        <p className="text-muted text-sm">Mặc định 7 ngày gần nhất, tối đa 90 ngày.</p>
        <Alert message={formError} />
        <div className="flex flex-wrap gap-3">
          <Button type="submit" disabled={audit.loading}>
            Tra cứu
          </Button>
          <Button type="button" onClick={download} disabled={!canExport || audit.exporting}>
            {audit.exporting ? "Đang xuất…" : "Tải CSV"}
          </Button>
        </div>
        <Alert message={audit.exportError} />
      </form>
      {audit.forbidden ? (
        <Alert message="Bạn không có quyền xem truy vết hệ thống." />
      ) : audit.idle ? (
        !formError && <p className="text-muted">{keyRequired}</p>
      ) : (
        <div className="grid gap-3">
          {audit.loading && <p role="status">Đang tải truy vết…</p>}
          <Alert message={timelineError} />
          {empty && <p className="text-muted">Không có bản ghi trong khoảng thời gian này.</p>}
          {audit.items.map((item) => (
            <TimelineArticle key={item.id} item={item} onCorrelation={pivot} />
          ))}
          {audit.hasMore && (
            <div>
              <Button disabled={audit.loadingMore} onClick={audit.loadMore}>
                {audit.loadingMore ? "Đang tải…" : "Tải thêm"}
              </Button>
            </div>
          )}
        </div>
      )}
    </section>
  );
}

type TenantPickerProps = {
  token: string;
  label?: string;
  error?: string;
  select: (tenant?: AdminTenantSummary) => void;
};

function TenantPicker({ token, label, error, select }: TenantPickerProps) {
  const [query, setQuery] = useState("");
  const [lookup, setLookup] = useState<{ matches?: AdminTenantSummary[]; error?: string }>({});
  useEffect(() => {
    if (query.trim().length < minimumQueryLength) return;
    let current = true;
    const timer = setTimeout(() => {
      void platformAdminApi(token)
        .searchTenants({ q: query.trim(), limit: 10 })
        .then((items) => {
          if (current) setLookup({ matches: items });
        })
        .catch((reason: unknown) => {
          if (current) setLookup({ error: messageOf(reason) });
        });
    }, 250);
    return () => {
      current = false;
      clearTimeout(timer);
    };
  }, [token, query]);

  return (
    <div className="grid content-start gap-1 text-sm sm:col-span-2">
      <Field
        label="Tìm tenant"
        name="tenant"
        placeholder="Tên hoặc slug tenant (ít nhất 2 ký tự)"
        error={error}
        value={query}
        onChange={(event) => {
          setQuery(event.target.value);
          setLookup({});
        }}
      />
      {label && (
        <div className="bg-app flex w-fit min-w-0 flex-wrap items-center gap-2 rounded-xl px-3 py-1">
          <span className="min-w-0 break-words">{label}</span>
          <Button type="button" onClick={() => select()}>
            Bỏ tenant
          </Button>
        </div>
      )}
      <Alert message={lookup.error} />
      {query.trim().length >= minimumQueryLength && !lookup.matches && !lookup.error && (
        <p role="status">Đang tìm tenant…</p>
      )}
      {lookup.matches?.length === 0 && <p className="text-muted">Không tìm thấy tenant.</p>}
      {lookup.matches?.map((item) => (
        <Button
          key={item.id}
          type="button"
          className="break-words text-left"
          onClick={() => select(item)}
        >
          {item.name} · {item.slug}
        </Button>
      ))}
    </div>
  );
}

type TimelineProps = { item: AuditTimelineItem; onCorrelation: (id: string) => void };

function TimelineArticle({ item, onCorrelation }: TimelineProps) {
  const { action, event, correlationId } = item;
  const heading = action ? `${sourceNames[action.source]} · ${action.action}` : event.eventType;
  return (
    <article className="border-line bg-paper grid min-w-0 gap-3 break-words rounded-xl border p-4 md:grid-cols-[13rem_minmax(0,1fr)]">
      <div className="min-w-0 text-sm">
        <p className="font-semibold">{item.kind === "ACTION" ? "Thao tác" : "Sự kiện"}</p>
        <time dateTime={item.occurredAt} className="text-muted">
          {formatDate(item.occurredAt)}
        </time>
        {correlationId && (
          <p>
            <Button onClick={() => onCorrelation(correlationId)}>Lọc theo mã này</Button>
          </p>
        )}
      </div>
      <div className="min-w-0 space-y-1">
        <h2 className="font-semibold">{heading}</h2>
        {action ? (
          <>
            <p>{action.actor.email ?? "Tài khoản không còn khả dụng"}</p>
            <p className="text-muted">{`${action.targetType} · ${action.targetId}`}</p>
            {action.reason && <p>Lý do: {action.reason}</p>}
            {changedFields(action.previous, action.next).map(({ key, before, after }) => (
              <p key={key} className="text-sm">
                <strong>{key}:</strong> {formatValue(before)} → {formatValue(after)}
              </p>
            ))}
          </>
        ) : (
          <>
            <p className="text-muted">{event.aggregateId}</p>
            <p>{`${deliveryNames[event.deliveryStatus]} · Số lần thử: ${event.attempts}`}</p>
            <p>Thời điểm gửi: {event.publishedAt ? formatDate(event.publishedAt) : "—"}</p>
          </>
        )}
      </div>
    </article>
  );
}

function Button({ className = "", ...props }: ComponentProps<"button">) {
  return <button type="button" className={`${buttonClass} ${className}`} {...props} />;
}

type FieldProps = ComponentProps<"input"> & { name: string; label: string; error?: string };

function Field({ name, label, error, ...props }: FieldProps) {
  const id = `trace-${name}`;
  return (
    <div className="grid content-start gap-1 text-sm">
      <label className="font-semibold" htmlFor={id}>
        {label}
      </label>
      <input
        {...props}
        id={id}
        name={name}
        className={fieldClass}
        aria-invalid={!!error}
        aria-describedby={error ? `${id}-error` : undefined}
      />
      <Alert id={`${id}-error`} message={error} />
    </div>
  );
}

function Alert({ message, id }: { message?: string; id?: string }) {
  if (!message) return null;
  return (
    <p id={id} role="alert" className="text-danger break-words text-sm">
      {message}
    </p>
  );
}
