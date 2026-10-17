import { useEffect, useState, type FormEvent } from "react";
import { hasPermission, useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { diagnosticApi, type Diagnostic } from "./api";
export function StudentDiagnostics() {
  const session = useAuthSession()?.session;
  const context = useActiveWorkspace();
  const workspace = context?.activeWorkspace;
  const [items, setItems] = useState<Diagnostic[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const allowed = Boolean(
    session && workspace && hasPermission(session, "ASSESSMENT_TAKE", workspace.workspaceId),
  );
  useEffect(() => {
    let active = true;
    setItems([]);
    setError("");
    setLoading(true);
    if (!session || !workspace || !allowed) {
      setLoading(false);
      return;
    }
    void diagnosticApi<Diagnostic[]>(session, workspace.workspaceId)
      .then((data) => {
        if (active) setItems(data);
      })
      .catch((reason: unknown) => {
        if (active)
          setError(reason instanceof Error ? reason.message : "Không tải được bài chẩn đoán.");
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [session, workspace, allowed]);
  async function submit(event: FormEvent<HTMLFormElement>, id: string) {
    event.preventDefault();
    if (!session || !workspace) return;
    const answers = Object.fromEntries(new FormData(event.currentTarget));
    setBusy(true);
    setError("");
    try {
      const updated = await diagnosticApi<Diagnostic>(
        session,
        workspace.workspaceId,
        `/${id}/submissions`,
        { answers },
      );
      setItems((current) => current.map((d) => (d.id === id ? updated : d)));
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Không nộp được bài.");
    } finally {
      setBusy(false);
    }
  }
  return (
    <section className="max-w-3xl space-y-6">
      <h1 className="text-3xl font-bold">Bài chẩn đoán</h1>
      <p>
        Đây là bài kiểm tra bổ sung theo nội dung giáo viên đã xác nhận lớp đã học. Việc tham gia
        lớp và làm bài chung không yêu cầu chẩn đoán.
      </p>
      <label>
        Không gian học tập
        <select
          className="border-line ml-3 rounded border p-2"
          value={workspace?.workspaceId ?? ""}
          onChange={(e) => context?.selectWorkspace(e.target.value)}
        >
          {context?.availableWorkspaces.map((w) => (
            <option key={w.workspaceId} value={w.workspaceId}>
              {w.workspaceName}
            </option>
          ))}
        </select>
      </label>
      {error && <p role="alert">{error}</p>}
      {!allowed ? (
        <p>Bạn không có quyền làm bài trong không gian này.</p>
      ) : loading ? (
        <p role="status">Đang tải…</p>
      ) : items.length === 0 ? (
        <p>Chưa có bài chẩn đoán được giao.</p>
      ) : (
        items.map((d) => (
          <form
            key={`${workspace?.workspaceId}-${d.id}`}
            onSubmit={(event) => void submit(event, d.id)}
            className="border-line bg-paper space-y-5 rounded-lg border p-6"
          >
            <h2 className="text-xl font-semibold">
              {d.subject} · {d.concepts.join(", ")}
            </h2>
            {d.completedAt ? (
              <div className="space-y-2">
                <p>Đã nộp. Kết quả chỉ phản ánh nội dung đã kiểm tra trong bài này.</p>
                {d.evidence.map((e) => (
                  <p key={e.concept}>
                    {e.concept}: đúng {e.correct}/{e.samples} câu.
                    {e.reviewQuestionIds.length > 0 &&
                      " Em có thể xem lại các câu trả lời sai cùng giáo viên."}
                  </p>
                ))}
              </div>
            ) : (
              <>
                {d.items.map((q, index) => (
                  <fieldset key={q.id} disabled={busy} className="space-y-2">
                    <legend className="font-semibold">
                      {index + 1}. {q.content}
                    </legend>
                    {q.options.map((o) => (
                      <label key={o.key} className="block">
                        <input required type="radio" name={q.id} value={o.key} className="mr-2" />
                        {o.key}. {o.content}
                      </label>
                    ))}
                  </fieldset>
                ))}
                <button
                  disabled={busy}
                  className="bg-brand rounded p-3 text-white disabled:opacity-50"
                >
                  Nộp bài chẩn đoán
                </button>
              </>
            )}
          </form>
        ))
      )}
    </section>
  );
}
