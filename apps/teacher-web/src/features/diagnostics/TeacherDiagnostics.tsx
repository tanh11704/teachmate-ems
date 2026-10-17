import { useEffect, useRef, useState, type FormEvent } from "react";
import { hasPermission, useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import type { Classroom } from "../classrooms/api";
import { searchQuestions, type Question } from "../questions/api";
import { diagnosticApi, type Diagnostic } from "./api";

const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function TeacherDiagnostics() {
  const session = useAuthSession()?.session;
  const workspace = useActiveWorkspace()?.activeWorkspace;
  const [assignmentAvailable, setAssignmentAvailable] = useState(false);
  const [concepts, setConcepts] = useState("");
  const [scopeConfirmed, setScopeConfirmed] = useState(false);
  const [items, setItems] = useState<Diagnostic[]>([]);
  const [classes, setClasses] = useState<Classroom[]>([]);
  const [classroomId, setClassroomId] = useState("");
  const [questions, setQuestions] = useState<Question[]>([]);
  const [selected, setSelected] = useState<string[]>([]);
  const [page, setPage] = useState(0);
  const [hasNext, setHasNext] = useState(false);
  const [searched, setSearched] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const request = useRef<{ signature: string; key: string } | null>(null);
  const scopeKey = `${session?.user.id ?? ""}:${workspace?.workspaceId ?? ""}:${classroomId}`;
  const currentScope = useRef(scopeKey);
  currentScope.current = scopeKey;
  const classroom = classes.find((c) => c.id === classroomId);
  const allowed = Boolean(
    session &&
    workspace &&
    hasPermission(session, "ASSESSMENT_MANAGE", workspace.workspaceId) &&
    hasPermission(session, "CONTENT_READ", workspace.workspaceId),
  );

  useEffect(() => {
    let active = true;
    request.current = null;
    setHasNext(false);
    setPage(0);
    setAssignmentAvailable(false);
    setConcepts("");
    setScopeConfirmed(false);
    setItems([]);
    setClasses([]);
    setClassroomId("");
    setQuestions([]);
    setSelected([]);
    setError("");
    setNotice("");
    setLoading(true);
    setSearched(false);
    if (!session || !workspace || !allowed) {
      setLoading(false);
      return;
    }
    void Promise.all([
      diagnosticApi<Diagnostic[]>(session, workspace.workspaceId),
      diagnosticApi<{
        assignmentAvailable: boolean;
        unavailableReason: string | null;
        classrooms: Classroom[];
      }>(session, workspace.workspaceId, "/context"),
    ])
      .then(([diagnostics, context]) => {
        if (active) {
          setItems(diagnostics);
          setClasses(context.classrooms);
          setAssignmentAvailable(context.assignmentAvailable);
        }
      })
      .catch((reason: unknown) => {
        if (active)
          setError(reason instanceof Error ? reason.message : "Không tải được bài bổ sung.");
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [session, workspace, allowed]);

  async function loadQuestions(nextPage: number) {
    if (!session || !workspace || !classroom) return;
    const captured = scopeKey;
    setBusy(true);
    setError("");
    try {
      const found = await searchQuestions(baseUrl, session, workspace.workspaceId, {
        subject: classroom.subject,
        lifecycle: "READY",
        page: nextPage,
        size: 100,
      });
      if (currentScope.current !== captured) return;
      const ready = found.items.filter(
        (q) => q.type === "MULTIPLE_CHOICE" && q.subject === classroom.subject,
      );
      if (nextPage === 0) {
        setSelected([]);
        setScopeConfirmed(false);
      }
      setQuestions((current) => (nextPage === 0 ? ready : [...current, ...ready]));
      setPage(nextPage);
      setHasNext(found.hasNext);
      setSearched(true);
    } catch (reason) {
      if (currentScope.current === captured)
        setError(reason instanceof Error ? reason.message : "Không tải được câu hỏi.");
    } finally {
      setBusy(false);
    }
  }

  async function start(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!session || !workspace || !classroom || !assignmentAvailable) return;
    const data = new FormData(event.currentTarget);
    const captured = scopeKey;
    setBusy(true);
    setError("");
    setNotice("");
    try {
      const payload = {
        classroomId,
        studentEmail: data.get("email"),
        subject: classroom.subject,
        concepts: String(data.get("concepts"))
          .split(",")
          .map((s) => s.trim())
          .filter(Boolean),
        scopeConfirmed: data.get("scopeConfirmed") === "on",
        questionIds: selected,
      };
      const signature = JSON.stringify([captured, payload]);
      if (request.current?.signature !== signature)
        request.current = { signature, key: crypto.randomUUID() };
      const diagnostic = await diagnosticApi<Diagnostic>(
        session,
        workspace.workspaceId,
        "",
        payload,
        request.current.key,
      );
      if (currentScope.current === captured) {
        setItems((current) => [diagnostic, ...current.filter((d) => d.id !== diagnostic.id)]);
        request.current = null;
        setNotice("Đã giao bài bổ sung trong phạm vi đã xác nhận.");
      }
    } catch (reason) {
      if (currentScope.current === captured)
        setError(reason instanceof Error ? reason.message : "Không giao được bài bổ sung.");
    } finally {
      setBusy(false);
    }
  }

  if (!session || !workspace) return null;
  if (!allowed) return <p>Bạn cần quyền quản lý bài đánh giá và đọc ngân hàng câu hỏi.</p>;
  return (
    <section className="space-y-6">
      <h1 className="text-3xl font-bold">Kiểm tra bổ sung cho học sinh vào muộn</h1>
      <p>
        Giáo viên tùy chọn giao bài theo nội dung lớp đã học. Học sinh vẫn tham gia lớp và làm bài
        chung khi bỏ qua. Kết quả chỉ phản ánh phạm vi đã kiểm tra.
      </p>
      {!loading && !assignmentAvailable && (
        <p role="status">
          Chưa thể giao bài bổ sung vì chức năng xác thực học sinh tham gia lớp chưa sẵn sàng. Bạn
          có thể chuẩn bị phạm vi và xem câu hỏi, hoặc bỏ qua kiểm tra bổ sung.
        </p>
      )}
      {error && <p role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}
      {loading ? (
        <p role="status">Đang tải…</p>
      ) : classes.length === 0 ? (
        <p>Chưa có lớp đang hoạt động để giao bài bổ sung.</p>
      ) : (
        <form onSubmit={start} className="border-line bg-paper grid gap-4 rounded-lg border p-6">
          <label>
            Lớp học
            <select
              required
              name="classroomId"
              className="border-line block w-full rounded border p-2"
              value={classroomId}
              disabled={busy}
              onChange={(e) => {
                setHasNext(false);
                setPage(0);
                setClassroomId(e.target.value);
                setConcepts("");
                setScopeConfirmed(false);
                setQuestions([]);
                setSelected([]);
                setSearched(false);
                setNotice("");
                setError("");
              }}
            >
              <option value="">Chọn lớp thuộc quyền quản lý</option>
              {classes.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name} · {c.subject}
                </option>
              ))}
            </select>
          </label>
          <label>
            Email học sinh đã tham gia lớp
            <input
              className="border-line block w-full rounded border p-2"
              name="email"
              type="email"
              required
              placeholder="hocsinh@example.com"
            />
          </label>
          <label>
            Concept lớp đã học (phân cách bằng dấu phẩy)
            <input
              className="border-line block w-full rounded border p-2"
              name="concepts"
              value={concepts}
              onChange={(e) => {
                setConcepts(e.target.value);
                setScopeConfirmed(false);
              }}
              required
              placeholder="Phương trình, Hàm số"
            />
          </label>
          <p>
            Chọn câu hỏi phù hợp với phạm vi đã dạy. Có thể tạo câu hỏi tại{" "}
            <a className="underline" href="/questions">
              ngân hàng câu hỏi
            </a>
            .
          </p>
          <button
            type="button"
            className="border-line rounded border p-2"
            disabled={busy || !classroom}
            onClick={() => void loadQuestions(0)}
          >
            Tải câu hỏi sẵn sàng
          </button>
          {searched && questions.length === 0 && (
            <p>
              Chưa có câu trắc nghiệm sẵn sàng. Có thể bỏ qua bài bổ sung và tiếp tục bài chung.
            </p>
          )}
          {questions.map((q) => (
            <label key={q.id} className="border-line rounded border p-3">
              <input
                type="checkbox"
                className="mr-2"
                disabled={busy || (!selected.includes(q.id) && selected.length >= 36)}
                checked={selected.includes(q.id)}
                onChange={(e) => {
                  const checked = e.target.checked;
                  setScopeConfirmed(false);
                  setSelected((ids) =>
                    checked ? [...ids, q.id] : ids.filter((id) => id !== q.id),
                  );
                }}
              />
              {q.content} · {q.concepts.join(", ")}
            </label>
          ))}
          {hasNext && (
            <button type="button" disabled={busy} onClick={() => void loadQuestions(page + 1)}>
              Tải thêm câu hỏi
            </button>
          )}
          <label>
            <input
              name="scopeConfirmed"
              type="checkbox"
              required
              className="mr-2"
              checked={scopeConfirmed}
              onChange={(e) => setScopeConfirmed(e.target.checked)}
            />
            Tôi xác nhận các concept trên đã được dạy trong lớp và câu hỏi đã chọn phù hợp phạm vi.
          </label>
          <button
            className="bg-brand rounded p-3 text-white disabled:opacity-50"
            disabled={busy || !classroom || selected.length === 0 || !assignmentAvailable}
          >
            Giao bài bổ sung ({selected.length} câu)
          </button>
          <button
            type="button"
            disabled={busy}
            className="border-line rounded border p-3"
            onClick={() => {
              setSelected([]);
              setScopeConfirmed(false);
              setNotice(
                "Đã bỏ qua kiểm tra bổ sung. Không tạo bài và không thay đổi việc tham gia lớp hay kết luận năng lực học sinh.",
              );
            }}
          >
            Bỏ qua kiểm tra bổ sung
          </button>
        </form>
      )}
      {!loading && items.length === 0 && (
        <p>Chưa có bài bổ sung trong các lớp thuộc quyền quản lý.</p>
      )}
      {items.map((d) => (
        <article key={d.id} className="border-line bg-paper space-y-3 rounded-lg border p-6">
          <h2 className="text-xl font-semibold">
            {d.studentEmail} · {d.subject} · {d.concepts.join(", ")}
          </h2>
          <p>{d.completedAt ? "Đã nộp" : "Chờ học sinh làm bài"}</p>
          <p>
            Phạm vi được giáo viên xác nhận lúc{" "}
            {new Date(d.scopeConfirmedAt).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" })}
            .
          </p>
          {d.completedAt ? (
            <>
              <p>Kết quả trong bài này; chưa phải kết luận năng lực lâu dài.</p>
              {d.evidence.map((e) => (
                <div key={e.concept}>
                  <p>
                    {e.concept}: đúng {e.correct}/{e.samples} câu.
                  </p>
                  {e.reviewQuestionIds.length > 0 && (
                    <>
                      <p>Gợi ý ôn lại nội dung của các câu trả lời sai:</p>
                      <ul>
                        {e.reviewQuestionIds.map((id) => (
                          <li key={id}>{d.items.find((q) => q.id === id)?.content}</li>
                        ))}
                      </ul>
                    </>
                  )}
                </div>
              ))}
            </>
          ) : (
            <p>Chưa có kết quả để nhận xét.</p>
          )}
        </article>
      ))}
    </section>
  );
}
