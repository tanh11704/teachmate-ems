import { ApiError } from "@teachmate/api-client";
import { useEffect, useState } from "react";
import { type Catalog, type Plan, type PlanVersion, type plansApi } from "./api";
import { PlanTermsForm } from "./PlanTermsForm";

const statuses = { SCHEDULED: "Đã hẹn", CURRENT: "Đang áp dụng", SUPERSEDED: "Đã thay thế" };
const time = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh",
  dateStyle: "medium",
  timeStyle: "short",
});

function differences(current: PlanVersion, previous: PlanVersion, catalog: Catalog) {
  const changes: string[] = [];
  for (const feature of catalog.features) {
    const enabled = current.terms.features.includes(feature.code);
    if (enabled !== previous.terms.features.includes(feature.code))
      changes.push(`${feature.name}: ${enabled ? "Bật" : "Tắt"}`);
  }
  for (const quota of catalog.quotas) {
    const value = (version: PlanVersion) => {
      const limit = version.terms.quotas.find((item) => item.code === quota.code);
      return limit?.unlimited ? "Không giới hạn" : String(limit?.limit ?? "Chưa cấu hình");
    };
    if (value(current) !== value(previous))
      changes.push(`${quota.name}: ${value(previous)} → ${value(current)}`);
  }
  return changes;
}

export function PlanDetail({
  api,
  code,
  catalog,
  onSaved,
}: {
  api: ReturnType<typeof plansApi>;
  code: string;
  catalog: Catalog;
  onSaved?: () => void;
}) {
  const [plan, setPlan] = useState<Plan>();
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const [editing, setEditing] = useState(false);
  const [notice, setNotice] = useState("");
  useEffect(() => {
    let active = true;
    setPlan(undefined);
    setError("");
    api.plan(code).then(
      (value) => {
        if (active) setPlan(value);
      },
      (failure: unknown) => {
        if (active)
          setError(failure instanceof ApiError ? failure.message : "Không thể tải lịch sử gói.");
      },
    );
    return () => {
      active = false;
    };
  }, [api, code, attempt]);
  const versions = [...(plan?.versions ?? [])].sort((a, b) => a.version - b.version);
  return (
    <section aria-label="Chi tiết gói" className="border-line grid gap-3 border-t pt-5">
      <h2 className="text-xl font-bold">{plan?.name ?? code} — Lịch sử phiên bản</h2>
      {notice && <p role="status">{notice}</p>}
      {plan && (
        <>
          <button
            className="text-brand underline"
            type="button"
            onClick={() => setEditing((value) => !value)}
          >
            {editing ? "Đóng tạo phiên bản" : "Tạo phiên bản mới"}
          </button>
          {editing && (
            <PlanTermsForm
              key={plan.latestVersion}
              api={api}
              catalog={catalog}
              plan={plan}
              onSaved={() => {
                setEditing(false);
                setNotice("Đã tạo phiên bản mới.");
                setAttempt((value) => value + 1);
                onSaved?.();
              }}
              onConflict={() => {
                setEditing(false);
                setNotice("Gói vừa được cập nhật, tải lại để xem phiên bản mới");
                setAttempt((value) => value + 1);
              }}
            />
          )}
        </>
      )}
      {error ? (
        <div role="alert" className="text-danger">
          <p>{error}</p>
          <button
            type="button"
            className="text-brand underline"
            onClick={() => setAttempt(attempt + 1)}
          >
            Tải lại chi tiết
          </button>
        </div>
      ) : !plan ? (
        <p role="status">Đang tải lịch sử…</p>
      ) : !versions.length ? (
        <p>Chưa có phiên bản.</p>
      ) : (
        <ol className="grid gap-3">
          {versions
            .slice()
            .reverse()
            .map((version) => {
              const previous = versions.find((item) => item.version === version.version - 1);
              const changes = previous ? differences(version, previous, catalog) : [];
              return (
                <li key={version.version} className="border-line bg-paper rounded-xl border p-4">
                  <h3 className="font-bold">
                    Phiên bản {version.version} · {statuses[version.status]}
                  </h3>
                  <p className="text-muted">
                    Hiệu lực:{" "}
                    <time dateTime={version.effectiveFrom}>
                      {time.format(new Date(version.effectiveFrom))}
                    </time>{" "}
                    (giờ Việt Nam)
                  </p>
                  <p className="whitespace-pre-line break-words">{version.changeNote}</p>
                  {!previous ? (
                    <p>Phiên bản đầu tiên.</p>
                  ) : (
                    <>
                      <p>So với phiên bản {previous.version}:</p>
                      {changes.length ? (
                        <ul className="list-inside list-disc">
                          {changes.map((change) => (
                            <li key={change}>{change}</li>
                          ))}
                        </ul>
                      ) : (
                        <p>Không thay đổi tính năng hoặc hạn mức.</p>
                      )}
                    </>
                  )}
                </li>
              );
            })}
        </ol>
      )}
    </section>
  );
}
