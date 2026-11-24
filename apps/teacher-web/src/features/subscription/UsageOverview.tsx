import type { ReactNode } from "react";
import { useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import type { Entitlement, EntitlementFeature, EntitlementQuota, QuotaCode } from "./api";
import {
  AlertIcon,
  CheckIcon,
  GaugeIcon,
  LockIcon,
  SchoolIcon,
  ShieldIcon,
  SparkleIcon,
  UsersIcon,
} from "./icons";
import {
  formatDate,
  formatDateTime,
  usagePercent,
  usageStatusLabels,
  usageStatusTones,
} from "./presentation";
import { useEntitlement } from "./useEntitlement";

const sourceLabels: Record<Entitlement["source"], string> = {
  DEFAULT_PLAN: "Gói mặc định",
  SUBSCRIPTION: "Gói đăng ký",
};

export function UsageOverview() {
  const session = useAuthSession()?.session;
  const workspace = useActiveWorkspace()?.activeWorkspace;
  const { entitlement, loading, error, forbidden, reload } = useEntitlement(
    session,
    workspace?.workspaceId,
  );
  if (!session || !workspace) return null;

  return (
    <section className="min-w-0">
      <div className="min-w-0">
        <p className="text-brand break-words text-sm font-semibold">{workspace.workspaceName}</p>
        <h1 className="mt-2 text-3xl font-bold">Gói & hạn mức</h1>
        <p className="text-muted mt-3 max-w-2xl">
          Theo dõi gói đang áp dụng, mức đã dùng của từng hạn mức và các tính năng có trong gói.
        </p>
      </div>

      {forbidden ? (
        <PermissionDenied />
      ) : loading && !entitlement ? (
        <LoadingState />
      ) : error && !entitlement ? (
        <ErrorState message={error} onRetry={reload} />
      ) : entitlement ? (
        <Overview entitlement={entitlement} refreshing={loading} onRefresh={reload} />
      ) : null}
    </section>
  );
}

function Overview({
  entitlement,
  refreshing,
  onRefresh,
}: {
  entitlement: Entitlement;
  refreshing: boolean;
  onRefresh: () => void;
}) {
  return (
    <>
      <article className="border-line bg-paper mt-8 flex min-w-0 flex-wrap items-center gap-4 rounded-xl border p-5 shadow-sm sm:p-6">
        <span className="bg-brand-soft text-brand grid size-12 shrink-0 place-items-center rounded-xl">
          <GaugeIcon className="size-6" />
        </span>
        <div className="min-w-0 flex-1 basis-56">
          <p className="text-muted text-xs font-bold uppercase tracking-[.12em]">Gói hiện tại</p>
          <h2 className="mt-1 break-words text-2xl font-bold">{entitlement.planName}</h2>
          <p className="text-muted mt-1 text-sm">
            Phiên bản {entitlement.version} · Hiệu lực từ {formatDate(entitlement.effectiveFrom)}
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-3">
          <span className="bg-brand-soft text-brand rounded-full px-3 py-1 text-xs font-bold">
            {sourceLabels[entitlement.source] ?? entitlement.source}
          </span>
          <button
            className="border-line text-brand hover:border-brand hover:bg-brand-soft cursor-pointer rounded-md border px-4 py-2 text-sm font-semibold disabled:cursor-wait disabled:opacity-60"
            disabled={refreshing}
            onClick={onRefresh}
            type="button"
          >
            {refreshing ? "Đang cập nhật…" : "Làm mới"}
          </button>
        </div>
      </article>

      <SectionHeading
        icon={<GaugeIcon />}
        title="Hạn mức sử dụng"
        description={
          entitlement.measuredAt
            ? `Số liệu đo lúc ${formatDateTime(entitlement.measuredAt)}.`
            : undefined
        }
      />
      {entitlement.quotas.length === 0 ? (
        <p className="border-line bg-paper text-muted mt-4 rounded-xl border p-5 text-sm">
          Gói này chưa cấu hình hạn mức nào.
        </p>
      ) : (
        <div className="mt-4 grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {entitlement.quotas.map((quota) => (
            <QuotaCard key={quota.code} quota={quota} />
          ))}
        </div>
      )}

      <SectionHeading icon={<SparkleIcon />} title="Tính năng trong gói" />
      {entitlement.features.length === 0 ? (
        <p className="border-line bg-paper text-muted mt-4 rounded-xl border p-5 text-sm">
          Gói này chưa có tính năng nâng cao nào.
        </p>
      ) : (
        <ul className="mt-4 grid gap-3 lg:grid-cols-2">
          {entitlement.features.map((feature) => (
            <FeatureRow feature={feature} key={feature.code} />
          ))}
        </ul>
      )}

      <aside className="border-brand/25 bg-brand-soft mt-8 flex min-w-0 items-start gap-4 rounded-xl border p-5">
        <span className="bg-paper text-brand grid size-10 shrink-0 place-items-center rounded-lg">
          <ShieldIcon />
        </span>
        <div className="min-w-0">
          <h2 className="break-words text-lg font-bold">Học sinh không phải trả phí riêng</h2>
          <p className="text-muted mt-1 break-words text-sm leading-6">
            Học sinh đã ghi danh vào lớp của không gian làm việc này dùng quyền theo gói của không
            gian làm việc. Hạn mức chỉ chặn việc tạo mới phía giáo viên; học sinh vẫn tham gia lớp,
            làm bài và xem kết quả bình thường.
          </p>
        </div>
      </aside>
    </>
  );
}

const quotaIcons: Record<QuotaCode, (props: { className?: string }) => ReactNode> = {
  CLASSROOMS: SchoolIcon,
  TEACHER_SEATS: UsersIcon,
  ACTIVE_STUDENTS: UsersIcon,
};

function QuotaCard({ quota }: { quota: EntitlementQuota }) {
  const Icon = quotaIcons[quota.code] ?? GaugeIcon;
  const percent = usagePercent(quota);
  const measured = quota.used !== null && !quota.unlimited && quota.limit !== null;
  const barTone =
    quota.usageStatus === "REACHED"
      ? "bg-danger"
      : quota.usageStatus === "NEAR_LIMIT"
        ? "bg-amber-500"
        : "bg-brand";
  return (
    <article
      aria-label={quota.name}
      className="border-line bg-paper flex min-w-0 flex-col rounded-xl border p-5 shadow-sm"
    >
      <div className="flex min-w-0 items-start gap-3">
        <span className="bg-brand-soft text-brand grid size-10 shrink-0 place-items-center rounded-lg">
          <Icon />
        </span>
        <h3 className="min-w-0 flex-1 break-words pt-2 font-semibold leading-snug">{quota.name}</h3>
      </div>
      <p className="mt-5 break-words text-3xl font-bold tabular-nums">
        {quota.unlimited ? (
          "Không giới hạn"
        ) : (
          <>
            {quota.used ?? "—"}
            <span className="text-muted text-lg font-semibold"> / {quota.limit ?? "—"}</span>
          </>
        )}
      </p>
      {!quota.unlimited && (
        <div
          aria-label={`Mức đã dùng ${quota.name}`}
          aria-valuemax={quota.limit ?? 0}
          aria-valuemin={0}
          aria-valuenow={measured ? Math.min(quota.used!, quota.limit!) : undefined}
          aria-valuetext={
            measured ? `${quota.used} trên ${quota.limit}` : usageStatusLabels.UNMEASURED
          }
          className="bg-app mt-4 h-2.5 w-full overflow-hidden rounded-full"
          role="progressbar"
        >
          <div className={`h-full rounded-full ${barTone}`} style={{ width: `${percent}%` }} />
        </div>
      )}
      <div className="mt-4 flex flex-wrap items-center justify-between gap-2">
        <span
          className={`rounded-full px-3 py-1 text-xs font-bold ${usageStatusTones[quota.usageStatus]}`}
        >
          {quota.unlimited ? "Không giới hạn" : usageStatusLabels[quota.usageStatus]}
        </span>
        {quota.measuredAt && (
          <span className="text-muted text-xs">
            Cập nhật lúc {formatDateTime(quota.measuredAt)}
          </span>
        )}
      </div>
      {quota.usageStatus === "UNMEASURED" && !quota.unlimited && (
        <p className="text-muted mt-3 break-words text-xs leading-5">
          Hạn mức này chưa được đo và chưa được áp dụng để chặn thao tác.
        </p>
      )}
    </article>
  );
}

function FeatureRow({ feature }: { feature: EntitlementFeature }) {
  return (
    <li className="border-line bg-paper flex min-w-0 items-center gap-3 rounded-xl border p-4">
      <span
        className={`grid size-9 shrink-0 place-items-center rounded-lg ${feature.granted ? "bg-emerald-50 text-emerald-700" : "bg-app text-muted"}`}
      >
        {feature.granted ? <CheckIcon /> : <LockIcon />}
      </span>
      <span className="min-w-0 flex-1 break-words font-medium">{feature.name}</span>
      <span
        className={`shrink-0 rounded-full px-3 py-1 text-xs font-bold ${feature.granted ? "bg-emerald-50 text-emerald-700" : "bg-app text-muted"}`}
      >
        {feature.granted ? "Đã bao gồm" : "Chưa có trong gói"}
      </span>
    </li>
  );
}

function SectionHeading({
  icon,
  title,
  description,
}: {
  icon: ReactNode;
  title: string;
  description?: string;
}) {
  return (
    <div className="mt-10 flex min-w-0 flex-wrap items-center gap-x-3 gap-y-1">
      <span className="text-brand">{icon}</span>
      <h2 className="text-xl font-bold">{title}</h2>
      {description && <p className="text-muted w-full text-sm">{description}</p>}
    </div>
  );
}

function LoadingState() {
  return (
    <div aria-busy="true" className="mt-8" role="status">
      <span className="sr-only">Đang tải gói và hạn mức…</span>
      <div className="bg-paper border-line h-28 animate-pulse rounded-xl border" />
      <div className="mt-10 grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
        {[0, 1, 2].map((item) => (
          <div className="bg-paper border-line h-44 animate-pulse rounded-xl border" key={item} />
        ))}
      </div>
    </div>
  );
}

function ErrorState({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <div
      className="border-danger/30 bg-danger-soft mt-8 flex min-w-0 flex-wrap items-start gap-4 rounded-xl border p-5"
      role="alert"
    >
      <AlertIcon className="text-danger mt-0.5 size-6 shrink-0" />
      <div className="min-w-0 flex-1 basis-56">
        <h2 className="text-danger font-bold">Không thể tải gói và hạn mức</h2>
        <p className="text-danger mt-1 break-words text-sm">{message}</p>
      </div>
      <button
        className="bg-brand cursor-pointer rounded-md px-4 py-2.5 text-sm font-semibold text-white shadow-sm hover:brightness-95"
        onClick={onRetry}
        type="button"
      >
        Thử lại
      </button>
    </div>
  );
}

function PermissionDenied() {
  return (
    <div className="border-line bg-paper mt-8 flex min-w-0 items-start gap-4 rounded-xl border p-6 shadow-sm">
      <span className="bg-app text-muted grid size-10 shrink-0 place-items-center rounded-lg">
        <LockIcon />
      </span>
      <div className="min-w-0">
        <h2 className="text-xl font-bold">Bạn không có quyền xem gói và hạn mức</h2>
        <p className="text-muted mt-2 break-words text-sm leading-6">
          Chỉ chủ sở hữu hoặc người được cấp quyền xem gói của không gian làm việc mới thấy trang
          này. Hãy liên hệ chủ không gian làm việc nếu bạn cần thông tin.
        </p>
      </div>
    </div>
  );
}
