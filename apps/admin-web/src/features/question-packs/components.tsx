import { useEffect, useState, type ButtonHTMLAttributes, type ReactNode } from "react";
import { Button as SharedButton } from "@teachmate/ui";
import type { ApiError } from "@teachmate/api-client";
import type { ListingStatus } from "./api";
import { questionPackAssets } from "./assets";

export const card = "border-line bg-paper min-w-0 rounded-2xl border p-4 sm:p-5";
export const field =
  "border-line bg-paper focus-visible:ring-brand min-w-0 w-full rounded-lg border px-3 py-2 text-ink focus-visible:ring-2 disabled:cursor-not-allowed disabled:opacity-65";
export const reviewDenied = "Bạn không có quyền duyệt gói câu hỏi.";
export const dialogButtons =
  "focus-visible:ring-brand w-full enabled:cursor-pointer focus-visible:ring-2 focus-visible:ring-offset-2 enabled:active:scale-[0.98] disabled:cursor-not-allowed sm:w-auto";

const STATUSES = {
  REVIEW: { label: "Chờ duyệt", style: "bg-attention/25 text-ink" },
  PUBLISHED: { label: "Đang bán", style: "bg-brand-soft text-brand" },
  UNLISTED: { label: "Đã gỡ", style: "bg-app text-muted" },
};

export function PackStatusBadge({ status }: { status: ListingStatus | "REVIEW" }) {
  const { label, style } = STATUSES[status];
  return (
    <span className={`inline-block rounded-full px-2.5 py-1 text-xs font-semibold ${style}`}>
      {label}
    </span>
  );
}
export function Button({
  className = "",
  primary = false,
  compact = false,
  danger = false,
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & {
  primary?: boolean;
  compact?: boolean;
  danger?: boolean;
}) {
  const colors = danger
    ? "border-danger/40 bg-danger-soft text-danger hover:border-danger hover:bg-danger/10"
    : primary
      ? "border-brand bg-brand text-white hover:bg-brand/90"
      : "border-line bg-paper text-ink hover:border-brand/40 hover:bg-brand-soft aria-pressed:border-brand/40 aria-pressed:bg-brand-soft";
  return (
    <SharedButton
      className={`focus-visible:ring-brand min-h-10 min-w-0 cursor-pointer rounded-lg border py-2 font-semibold focus-visible:ring-2 focus-visible:ring-offset-2 active:scale-[0.98] disabled:cursor-not-allowed disabled:opacity-50 disabled:active:scale-100 ${compact ? "px-1 text-xs" : "px-3 text-sm"} ${colors} ${className}`}
      {...props}
    />
  );
}
const dateFormat = new Intl.DateTimeFormat("vi-VN", {
  dateStyle: "short",
  timeStyle: "short",
  timeZone: "Asia/Ho_Chi_Minh",
});

export function PackTime({ at }: { at: string }) {
  return <time dateTime={at}>{dateFormat.format(new Date(at))}</time>;
}

export function DraftField({
  label,
  readOnlyText,
  children,
}: {
  label: string;
  readOnlyText?: string;
  children: ReactNode;
}) {
  const classes = "block min-w-0 space-y-1 text-sm font-medium";
  if (readOnlyText !== undefined) {
    return (
      <div className={classes}>
        <p>{label}</p>
        <p className="bg-app text-muted wrap-anywhere whitespace-pre-wrap rounded-lg px-3 py-2">
          {readOnlyText || "—"}
        </p>
      </div>
    );
  }
  return (
    <label className={classes}>
      <span>{label}</span>
      {children}
    </label>
  );
}

export function ErrorNotice({
  error,
  denied = "Bạn không có quyền quản lý gói câu hỏi.",
}: {
  error: ApiError;
  denied?: string;
}) {
  return (
    <div role="alert" className="bg-danger-soft text-danger wrap-anywhere rounded-xl p-3 text-sm">
      <p className="font-semibold">
        {error.status === 403 && error.code !== "PACK_SELF_REVIEW_FORBIDDEN"
          ? denied
          : error.message}
      </p>
      {error.fieldErrors.length > 0 && (
        <ul className="mt-2 list-inside list-disc">
          {error.fieldErrors.map(({ field, code, message }) => {
            const item = /^\/items\/(\d+)/.exec(field);
            return (
              <li key={`${field}-${code}`}>
                {item ? `Câu ${Number(item[1]) + 1} · ` : ""}
                {message}
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}

export function Pager({
  page,
  hasNext,
  label,
  change,
  disabled = false,
}: {
  page: number;
  hasNext: boolean;
  label: string;
  change: (page: number) => void;
  disabled?: boolean;
}) {
  if (page === 0 && !hasNext) return null;
  return (
    <nav aria-label={label} className="mt-3 grid grid-cols-2 gap-2">
      <Button type="button" disabled={disabled || page === 0} onClick={() => change(page - 1)}>
        Trang trước
      </Button>
      <Button type="button" disabled={disabled || !hasNext} onClick={() => change(page + 1)}>
        Trang sau
      </Button>
    </nav>
  );
}

type CoverPreviewProps = {
  loadCover: (id: string, signal: AbortSignal) => Promise<Blob>;
  file?: File;
  id: string;
};

export function CoverPreview({ loadCover, file, id }: CoverPreviewProps) {
  const [result, setResult] = useState<CoverPreviewProps & { src?: string; failed: boolean }>();
  const current =
    result?.id === id && result.file === file && result.loadCover === loadCover
      ? result
      : undefined;
  useEffect(() => {
    const controller = new AbortController();
    let url: string | undefined;
    const load = file ? Promise.resolve(file) : id ? loadCover(id, controller.signal) : undefined;
    void load?.then(
      (image) => {
        if (controller.signal.aborted) return;
        url = URL.createObjectURL(image);
        setResult({ id, file, loadCover, src: url, failed: false });
      },
      () => {
        if (!controller.signal.aborted) setResult({ id, file, loadCover, failed: true });
      },
    );
    return () => {
      controller.abort();
      if (url) URL.revokeObjectURL(url);
    };
  }, [loadCover, file, id]);
  return (
    <div className="from-app to-brand-soft text-muted bg-linear-to-br grid aspect-video w-full place-items-center overflow-hidden rounded-xl">
      {current?.src && !current.failed ? (
        <img
          className="h-full w-full object-cover"
          width={640}
          height={360}
          alt="Ảnh bìa gói câu hỏi"
          loading="lazy"
          src={current.src}
          onError={() =>
            setResult((previous) =>
              previous === current ? { ...current, failed: true } : previous,
            )
          }
        />
      ) : (
        <div className="grid justify-items-center gap-2 p-3 text-center text-xs">
          <img {...questionPackAssets.coverFallback} />
          {current?.failed
            ? "Không thể xem trước ảnh bìa"
            : id || file
              ? "Đang tải ảnh bìa"
              : "Ảnh bìa xem trước"}
        </div>
      )}
    </div>
  );
}

export function SectionTitle({ icon, children }: { icon: ReactNode; children: ReactNode }) {
  return (
    <h2 className="text-ink flex items-center gap-2 text-base font-bold">
      <span
        aria-hidden="true"
        className="bg-brand-soft text-brand grid size-8 shrink-0 place-items-center rounded-lg"
      >
        {icon}
      </span>
      {children}
    </h2>
  );
}
