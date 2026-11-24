import { ApiError } from "@teachmate/api-client";
import { Button } from "@teachmate/ui";
import { AnimatePresence } from "framer-motion";
import { useEffect, useMemo, useState } from "react";
import { featureFlagsApi, type FeatureFlagSummary } from "./api";
import { CreateFlagDialog } from "./CreateFlagDialog";
import { FeatureFlagDetail } from "./FeatureFlagDetail";
import { IconFlag, IconPlus, IconRefresh, IconServer, IconShield } from "./icons";
import {
  badge,
  environmentLabels,
  offBadge,
  onBadge,
  primaryButton,
  secondaryButton,
} from "./labels";

type LoadError = { message: string; forbidden: boolean };

function StateBadge({ enabled }: { enabled: boolean }) {
  return (
    <span className={`${badge} ${enabled ? onBadge : offBadge}`}>{enabled ? "BẬT" : "TẮT"}</span>
  );
}

function ruleCounts(flag: FeatureFlagSummary) {
  return `${flag.environmentRuleCount} môi trường · ${flag.tenantRuleCount} tenant`;
}

export function FeatureFlagsPage({ token }: { token: string }) {
  const api = useMemo(() => featureFlagsApi(token), [token]);
  const [flags, setFlags] = useState<FeatureFlagSummary[]>();
  const [error, setError] = useState<LoadError>();
  const [attempt, setAttempt] = useState(0);
  const [creating, setCreating] = useState(false);
  const [selected, setSelected] = useState<string>();
  const [notice, setNotice] = useState("");

  useEffect(() => {
    let active = true;
    setError(undefined);
    api.list().then(
      (value) => {
        if (active) setFlags(value);
      },
      (failure: unknown) => {
        if (!active) return;
        setFlags(undefined);
        if (failure instanceof ApiError && failure.status === 403)
          setError({ message: "Bạn không có quyền quản lý cờ tính năng.", forbidden: true });
        else
          setError({
            message: failure instanceof ApiError ? failure.message : "Không thể tải cờ tính năng.",
            forbidden: false,
          });
      },
    );
    return () => {
      active = false;
    };
  }, [api, attempt]);

  const environment = flags?.[0]?.currentEnvironment;
  const misconfigured = flags !== undefined && flags.length > 0 && environment === null;

  return (
    <section className="grid min-w-0 gap-6">
      <header className="flex flex-wrap items-end justify-between gap-4">
        <div className="min-w-0">
          <p className="text-brand text-xs font-bold uppercase tracking-[.18em]">Vận hành</p>
          <h1 className="font-display mt-2 flex items-center gap-3 text-3xl font-bold">
            <IconFlag className="text-brand size-7" />
            Cờ tính năng
          </h1>
          <p className="text-muted mt-2 max-w-2xl">
            Bật / tắt tính năng theo môi trường hoặc tenant để thử nghiệm và rollback nhanh, không
            cần build lại. Mọi thay đổi đều được ghi lịch sử kèm lý do.
          </p>
        </div>
        {!error?.forbidden && (
          <Button
            type="button"
            className={primaryButton}
            disabled={!flags}
            onClick={() => setCreating(true)}
          >
            <IconPlus />
            Tạo cờ
          </Button>
        )}
      </header>

      {notice && (
        <p role="status" className="bg-brand-soft rounded-md p-3 text-sm">
          {notice}
        </p>
      )}

      {flags && flags.length > 0 && (
        <div
          className={`flex items-center gap-3 rounded-xl border p-4 ${misconfigured ? "" : "flex-wrap"} ${misconfigured ? "border-danger/40 bg-danger-soft text-danger" : "border-line bg-paper"}`}
          role={misconfigured ? "alert" : undefined}
        >
          {misconfigured ? (
            <>
              <IconShield className="size-5" />
              <p className="min-w-0 font-semibold">
                Thiếu cấu hình môi trường — mọi cờ đang ở chế độ an toàn (TẮT)
              </p>
            </>
          ) : (
            <>
              <IconServer className="text-brand size-5" />
              <p className="min-w-0">
                Môi trường đang chạy:{" "}
                <span className={`${badge} bg-brand text-white`}>
                  {environment ? environmentLabels[environment] : "—"}
                </span>
              </p>
              <p className="text-muted min-w-0 text-sm">
                Quy tắc cho môi trường khác chỉ lưu trong cơ sở dữ liệu của môi trường này.
              </p>
            </>
          )}
        </div>
      )}

      {error ? (
        <div role="alert" className="bg-danger-soft text-danger grid gap-3 rounded-xl p-4">
          <p className="flex items-center gap-2 font-semibold">
            <IconShield className="size-5" />
            {error.message}
          </p>
          {!error.forbidden && (
            <button
              type="button"
              className={`${secondaryButton} bg-paper text-ink justify-self-start`}
              onClick={() => setAttempt((value) => value + 1)}
            >
              <IconRefresh />
              Thử lại
            </button>
          )}
        </div>
      ) : !flags ? (
        <p role="status" className="text-muted">
          Đang tải cờ tính năng…
        </p>
      ) : !flags.length ? (
        <div className="border-line bg-paper grid justify-items-center gap-3 rounded-xl border border-dashed p-10 text-center">
          <span className="bg-brand-soft text-brand grid size-12 place-items-center rounded-full">
            <IconFlag className="size-6" />
          </span>
          <p className="text-muted max-w-md">
            Chưa có cờ tính năng nào. Cờ mới luôn ở trạng thái TẮT.
          </p>
        </div>
      ) : (
        <>
          <ul className="grid gap-3 sm:hidden" aria-label="Danh sách cờ tính năng">
            {flags.map((flag) => (
              <li
                key={flag.key}
                className="border-line bg-paper grid min-w-0 gap-2 rounded-xl border p-4"
              >
                <span className="flex min-w-0 items-start justify-between gap-3">
                  <button
                    type="button"
                    className="action-link text-brand min-w-0 break-all text-left font-mono text-sm"
                    onClick={() => setSelected(flag.key)}
                    aria-label={`Xem cờ ${flag.name}`}
                  >
                    {flag.key}
                  </button>
                  <StateBadge enabled={flag.currentEnvironmentEnabled} />
                </span>
                <span className="break-words font-semibold">{flag.name}</span>
                <span className="text-muted text-sm">
                  {ruleCounts(flag)} · Phiên bản {flag.revision}
                </span>
              </li>
            ))}
          </ul>
          <div className="border-line bg-paper hidden overflow-x-auto rounded-xl border sm:block">
            <table className="w-full text-left text-sm">
              <caption className="sr-only">Danh sách cờ tính năng</caption>
              <thead className="bg-app/60 text-muted">
                <tr>
                  {["Mã cờ", "Tên", "Trạng thái hiện tại", "Quy tắc", "Phiên bản"].map((label) => (
                    <th className="whitespace-nowrap p-3 font-semibold" scope="col" key={label}>
                      {label}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {flags.map((flag) => (
                  <tr key={flag.key} className="border-line hover:bg-app/50 border-t">
                    <td className="p-3">
                      <button
                        type="button"
                        className="action-link text-brand whitespace-nowrap text-left font-mono"
                        onClick={() => setSelected(flag.key)}
                        aria-label={`Xem cờ ${flag.name}`}
                      >
                        {flag.key}
                      </button>
                    </td>
                    <td className="p-3">
                      <span className="block font-semibold">{flag.name}</span>
                      {flag.description && (
                        <span className="text-muted line-clamp-2 block text-xs">
                          {flag.description}
                        </span>
                      )}
                    </td>
                    <td className="p-3">
                      <StateBadge enabled={flag.currentEnvironmentEnabled} />
                    </td>
                    <td className="text-muted p-3">
                      <span className="block whitespace-nowrap">
                        {flag.environmentRuleCount} môi trường
                      </span>
                      <span className="block whitespace-nowrap">{flag.tenantRuleCount} tenant</span>
                    </td>
                    <td className="p-3">{flag.revision}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}

      <AnimatePresence>
        {creating && (
          <CreateFlagDialog
            key="create"
            api={api}
            onClose={() => setCreating(false)}
            onCreated={(flag) => {
              setCreating(false);
              setNotice(`Đã tạo cờ ${flag.key} ở trạng thái TẮT.`);
              setAttempt((value) => value + 1);
            }}
          />
        )}
        {selected && (
          <FeatureFlagDetail
            key={`detail:${selected}`}
            api={api}
            flagKey={selected}
            onClose={() => setSelected(undefined)}
            onSaved={() => setAttempt((value) => value + 1)}
          />
        )}
      </AnimatePresence>
    </section>
  );
}
