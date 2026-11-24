import { Link } from "react-router-dom";
import type { EntitlementQuota } from "./api";
import { AlertIcon } from "./icons";
import { needsNotice, quotaMessage } from "./presentation";

export function QuotaNotice({ quota, id }: { quota: EntitlementQuota | undefined; id?: string }) {
  if (!needsNotice(quota)) return null;
  const reached = quota.usageStatus === "REACHED";
  return (
    <div
      className={`mt-5 flex min-w-0 items-start gap-3 rounded-xl border p-4 text-sm ${reached ? "border-danger/30 bg-danger-soft text-danger" : "border-amber-200 bg-amber-50 text-amber-900"}`}
      id={id}
      role={reached ? "alert" : "status"}
    >
      <AlertIcon className="mt-0.5 size-5 shrink-0" />
      <div className="min-w-0 flex-1">
        <p className="break-words font-semibold">
          {reached ? `Đã đạt giới hạn ${quota.name.toLocaleLowerCase("vi-VN")}` : "Hạn mức sắp hết"}
        </p>
        <p className="mt-1 break-words leading-6">{quotaMessage(quota)}</p>
        <Link className="action-link mt-2 inline-block text-current" to="/usage">
          Xem gói & hạn mức →
        </Link>
      </div>
    </div>
  );
}
