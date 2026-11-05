import { ClassroomInvitations } from "./ClassroomInvitations";
import { useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import { panelTransition } from "@teachmate/ui";
import { MyClassrooms } from "./MyClassrooms";
import type { LoginSession } from "@teachmate/auth";
import { useAuthSession } from "@teachmate/auth/react";
import type { JoinPreview } from "./api";
import { useStudentEnrollment } from "./useStudentEnrollment";
import { initialJoinCode } from "./invitation";
export function StudentClassrooms() {
  const session = useAuthSession()?.session;
  const [initialCode] = useState(initialJoinCode);
  const [revision, setRevision] = useState(0);
  const [highlight, setHighlight] = useState("");
  const join = (
    <StudentJoinForm
      key={`join-${session?.user.id ?? "anonymous"}`}
      session={session ?? null}
      initialCode={initialCode}
      onJoined={(item) => {
        setHighlight(item.classroomId);
        setRevision((value) => value + 1);
      }}
    />
  );
  const mine = session && (
    <MyClassrooms
      key={`mine-${session.user.id}`}
      session={session}
      revision={revision}
      highlightClassroomId={highlight}
    />
  );
  return (
    <div className="w-full max-w-3xl space-y-6">
      <h1 className="text-2xl font-bold">Lớp học</h1>
      {session && (
        <ClassroomInvitations
          key={`invitations-${session.user.id}`}
          session={session}
          onAccepted={(classroomId) => {
            setHighlight(classroomId);
            setRevision((value) => value + 1);
          }}
        />
      )}
      {initialCode ? (
        <>
          {join}
          {mine}
        </>
      ) : (
        <>
          {mine}
          {join}
        </>
      )}
    </div>
  );
}
export function StudentJoinForm({
  session,
  onJoined,
  initialCode = "",
}: {
  session: LoginSession | null;
  onJoined: (classroom: JoinPreview) => void;
  initialCode?: string;
}) {
  const {
    tenantId,
    code,
    changeCode,
    preview,
    joinedClass,
    busy,
    error,
    codeInvalid,
    submit,
    confirm,
    knownName,
    displayName,
    setDisplayName,
    nameWarning,
    retryName,
  } = useStudentEnrollment(session, onJoined, initialCode);
  const [editingName, setEditingName] = useState(false);
  return (
    <section
      className="border-line bg-paper rounded-xl border p-5 sm:p-6"
      aria-labelledby="join-title"
    >
      <h2 id="join-title" className="text-xl font-bold">
        Tham gia lớp học
      </h2>
      {!tenantId ? (
        <p role="alert" className="bg-danger-soft text-danger mt-3 rounded-md p-3">
          Bạn cần tư cách học sinh đang hoạt động để tham gia lớp.
        </p>
      ) : (
        <>
          <p id="join-code-help" className="text-muted mt-2 text-sm">
            Nhập mã hoặc dán liên kết mời giáo viên chia sẻ.
          </p>
          <form
            className="mt-4 flex flex-wrap items-end gap-3"
            onSubmit={(event) => {
              event.preventDefault();
              void submit();
            }}
          >
            <label className="min-w-0 flex-1" htmlFor="join-code">
              Mã tham gia
              <input
                className={`mt-2 w-full rounded-md border p-3 font-mono uppercase tracking-[.18em] ${codeInvalid ? "border-danger" : "border-line focus:border-brand"}`}
                id="join-code"
                value={code}
                onChange={(event) => changeCode(event.target.value)}
                onPaste={(event) => {
                  const text = event.clipboardData.getData("text");
                  if (text.includes("?")) {
                    event.preventDefault();
                    changeCode(text);
                  }
                }}
                aria-invalid={codeInvalid}
                aria-describedby={`join-code-help${codeInvalid ? " join-error" : ""}`}
                autoComplete="off"
                autoCapitalize="characters"
                spellCheck={false}
                inputMode="text"
                placeholder="ABCD2345"
                required
                disabled={busy}
              />
            </label>
            <button
              className="bg-brand rounded-md px-5 py-3 font-semibold text-white enabled:hover:brightness-95 disabled:opacity-60"
              disabled={busy}
              type="submit"
            >
              {busy ? "Đang xử lý…" : "Tìm lớp"}
            </button>
          </form>
          <AnimatePresence initial={false}>
            {preview && (
              <motion.form
                key={preview.name}
                initial={{ opacity: 0, y: 8 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -4 }}
                transition={panelTransition}
                className="border-brand bg-brand-soft mt-5 space-y-4 rounded-lg border p-4"
                onSubmit={(event) => {
                  event.preventDefault();
                  void confirm();
                }}
                aria-labelledby="preview-title"
              >
                <div>
                  <h3 id="preview-title" className="text-xl font-semibold">
                    {preview.name}
                  </h3>
                  <p className="text-muted">
                    {preview.subject} {preview.gradeLevel}
                  </p>
                </div>
                {!knownName || editingName ? (
                  <label className="block text-sm font-semibold" htmlFor="join-name">
                    Tên của bạn trong lớp{" "}
                    <span className="text-muted font-normal">(không bắt buộc)</span>
                    <input
                      id="join-name"
                      value={displayName}
                      onChange={(event) => setDisplayName(event.target.value)}
                      maxLength={100}
                      autoComplete="name"
                      placeholder="Ví dụ: Nguyễn Minh An"
                      aria-describedby="join-name-help"
                      className="border-line bg-paper mt-2 w-full rounded-md border p-3"
                      disabled={busy}
                    />
                    <span id="join-name-help" className="text-muted mt-1 block font-normal">
                      {knownName ? "Để trống để giữ tên hiện tại. " : ""}Tên này sẽ hiển thị với
                      giáo viên ở các lớp bạn tham gia.
                    </span>
                  </label>
                ) : (
                  <p className="text-sm">
                    Tên trong lớp: <strong>{knownName}</strong> ·{" "}
                    <button
                      type="button"
                      className="action-link text-brand"
                      onClick={() => setEditingName(true)}
                    >
                      Sửa
                    </button>
                  </p>
                )}
                <button
                  className="bg-brand rounded-md px-5 py-3 font-semibold text-white enabled:hover:brightness-95 disabled:opacity-60"
                  type="submit"
                  disabled={busy}
                >
                  {busy ? "Đang tham gia…" : "Xác nhận tham gia"}
                </button>
              </motion.form>
            )}
          </AnimatePresence>
          {joinedClass && (
            <motion.p
              initial={{ opacity: 0, scale: 0.98 }}
              animate={{ opacity: 1, scale: 1 }}
              transition={panelTransition}
              role="status"
              className="border-success text-success mt-5 rounded-md border p-4"
            >
              Bạn đã vào lớp <strong>{joinedClass.name}</strong>.
            </motion.p>
          )}
          {nameWarning && (
            <form
              className="border-(--warning) mt-3 space-y-3 rounded-md border p-4"
              aria-labelledby="name-warning"
              onSubmit={(event) => {
                event.preventDefault();
                void retryName();
              }}
            >
              <p id="name-warning" role="status" className="text-sm">
                {nameWarning}
              </p>
              <label className="block text-sm font-semibold" htmlFor="retry-name">
                Tên của bạn trong lớp
                <input
                  id="retry-name"
                  value={displayName}
                  onChange={(event) => setDisplayName(event.target.value)}
                  maxLength={100}
                  autoComplete="name"
                  className="border-line bg-paper mt-2 w-full rounded-md border p-3 font-normal"
                  disabled={busy}
                />
              </label>
              <button
                className="border-line enabled:hover:bg-app rounded-md border px-4 py-2 font-semibold disabled:opacity-60"
                type="submit"
                disabled={busy || !displayName.trim()}
              >
                {busy ? "Đang lưu…" : "Lưu lại tên"}
              </button>
            </form>
          )}
          {error && (
            <p
              id="join-error"
              className="bg-danger-soft text-danger mt-4 rounded-md p-3"
              role="alert"
            >
              {error}
            </p>
          )}
        </>
      )}
    </section>
  );
}
