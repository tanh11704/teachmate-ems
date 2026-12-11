import { useEffect, useMemo, useRef, useState } from "react";
import { useAuthSession } from "@teachmate/auth/react";
import { Button, ConfirmDialog, CountedTextarea } from "@teachmate/ui";
import {
  appealStatuses,
  moderationActions,
  moderationProblem,
  moderationTime,
  personalModerationApi,
  type PersonalDecision,
  type PersonalModerationApi,
} from "@teachmate/api-client/moderation";
import { ModerationNotices } from "./ModerationNotices";

const base = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
const primary =
  "bg-brand focus-visible:ring-brand/30 rounded-xl px-4 py-2.5 font-semibold text-white enabled:hover:brightness-95 focus-visible:ring-4 disabled:opacity-60";

export function ModerationDecisionsPage() {
  const session = useAuthSession()?.session;
  return session ? (
    <ModerationContent key={session.accessToken} token={session.accessToken} />
  ) : null;
}

function ModerationContent({ token }: { token: string }) {
  const api = useMemo(() => personalModerationApi(base, token), [token]);
  const [section, setSection] = useState<"decisions" | "notices">("decisions");
  return (
    <section className="w-full min-w-0 max-w-4xl space-y-5 self-start">
      <header>
        <h1 className="font-display text-3xl font-bold">Quyết định kiểm duyệt của tôi</h1>
        <p className="text-muted mt-2 text-sm">
          Xem thời hạn khiếu nại và thông báo liên quan đến tài khoản của bạn.
        </p>
      </header>
      <div
        role="group"
        aria-label="Nội dung kiểm duyệt"
        className="border-line bg-paper flex flex-wrap gap-2 rounded-xl border p-2"
      >
        {(["decisions", "notices"] as const).map((item) => (
          <Button
            key={item}
            aria-pressed={section === item}
            onClick={() => setSection(item)}
            className={`focus-visible:ring-brand/30 rounded-lg px-3 py-2 text-sm font-semibold focus-visible:ring-4 ${section === item ? "bg-brand-soft text-brand" : "text-muted hover:bg-app"}`}
          >
            {item === "decisions" ? "Quyết định" : "Thông báo kiểm duyệt"}
          </Button>
        ))}
      </div>
      {section === "decisions" ? <DecisionList api={api} /> : <ModerationNotices api={api} />}
    </section>
  );
}

function DecisionList({ api }: { api: PersonalModerationApi }) {
  const [items, setItems] = useState<PersonalDecision[] | null>(null);
  const [error, setError] = useState("");
  const [revision, setRevision] = useState(0);
  const [selected, setSelected] = useState<PersonalDecision | null>(null);
  const [notice, setNotice] = useState("");

  useEffect(() => {
    const controller = new AbortController();
    void api.decisions(controller.signal).then(
      (data) => {
        if (!controller.signal.aborted) setItems(data);
      },
      (cause: unknown) => {
        if (!controller.signal.aborted)
          setError(moderationProblem(cause, "Không thể tải quyết định."));
      },
    );
    return () => controller.abort();
  }, [api, revision]);

  if (error)
    return (
      <div className="bg-danger-soft text-danger space-y-3 rounded-xl p-4">
        <p role="alert">{error}</p>
        <Button
          className="border-line hover:bg-paper rounded-lg border px-4 py-2"
          onClick={() => {
            setError("");
            setItems(null);
            setRevision((n) => n + 1);
          }}
        >
          Thử lại
        </Button>
      </div>
    );
  if (!items)
    return (
      <p role="status" className="text-muted">
        Đang tải quyết định…
      </p>
    );

  return (
    <>
      {notice && (
        <p role="status" className="bg-brand-soft text-brand rounded-xl p-3 text-sm">
          {notice}
        </p>
      )}
      {!items.length ? (
        <p className="border-line bg-paper text-muted rounded-2xl border p-6">
          Bạn chưa có quyết định kiểm duyệt.
        </p>
      ) : (
        <ul className="grid gap-3">
          {items.map((item) => {
            const canAppeal =
              item.appealDeadline && Date.parse(item.appealDeadline) > Date.now() && !item.appeal;
            return (
              <li
                key={item.id}
                className="border-line bg-paper min-w-0 rounded-2xl border p-4 sm:p-6"
              >
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <h2 className="text-lg font-bold">{moderationActions[item.action]}</h2>
                  <time dateTime={item.decidedAt} className="text-muted text-sm">
                    {moderationTime(item.decidedAt)}
                  </time>
                </div>
                <p className="text-muted wrap-anywhere mt-2 text-sm">{item.reason}</p>
                {item.appealDeadline && (
                  <p className="mt-3 text-sm">
                    Hạn khiếu nại · {moderationTime(item.appealDeadline)}
                  </p>
                )}
                {item.appeal ? (
                  <p className="bg-brand-soft text-brand mt-3 w-fit rounded-full px-3 py-1 text-sm font-medium">
                    Khiếu nại · {appealStatuses[item.appeal.status]}
                  </p>
                ) : canAppeal ? (
                  <Button
                    className={`mt-3 w-full sm:w-auto ${primary}`}
                    onClick={() => {
                      setNotice("");
                      setSelected(item);
                    }}
                  >
                    Gửi khiếu nại
                  </Button>
                ) : (
                  item.appealDeadline && (
                    <p className="text-muted mt-2 text-sm">Đã hết hạn khiếu nại.</p>
                  )
                )}
              </li>
            );
          })}
        </ul>
      )}
      {selected && (
        <AppealDialog
          key={selected.id}
          onClose={() => setSelected(null)}
          submit={async (statement) => {
            const appeal = await api.appeal(selected.id, statement);
            setItems(
              (current) =>
                current?.map((item) => (item.id === selected.id ? { ...item, appeal } : item)) ??
                null,
            );
            setNotice("Đã gửi khiếu nại.");
            setSelected(null);
          }}
        />
      )}
    </>
  );
}

function AppealDialog({
  submit,
  onClose,
}: {
  submit: (statement: string) => Promise<void>;
  onClose: () => void;
}) {
  const [statement, setStatement] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const pending = useRef(false);
  async function confirm() {
    if (pending.current) return;
    if (!statement.trim()) {
      setError("Vui lòng nhập nội dung khiếu nại.");
      return;
    }
    pending.current = true;
    setBusy(true);
    setError("");
    try {
      await submit(statement.trim());
    } catch (cause) {
      setError(moderationProblem(cause, "Không thể gửi khiếu nại. Vui lòng thử lại."));
    } finally {
      pending.current = false;
      setBusy(false);
    }
  }
  return (
    <ConfirmDialog
      title="Gửi khiếu nại"
      description="Trình bày lý do bạn muốn quyết định được xem xét lại."
      confirmLabel="Gửi khiếu nại"
      busy={busy}
      onCancel={onClose}
      onConfirm={() => void confirm()}
    >
      <div className="mt-4">
        <CountedTextarea
          label="Nội dung khiếu nại"
          value={statement}
          limit={1000}
          required
          disabled={busy}
          onChange={(value) => {
            setStatement(value);
            setError("");
          }}
          error={error}
        />
      </div>
    </ConfirmDialog>
  );
}
