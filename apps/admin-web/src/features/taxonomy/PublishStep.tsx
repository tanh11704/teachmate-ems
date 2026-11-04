import { useRef, useState, type SyntheticEvent } from "react";
import { AnimatePresence } from "framer-motion";
import { ConfirmDialog } from "@teachmate/ui";
import { primaryButton, secondaryButton } from "./InlineName";
import type { Publishing } from "./usePublishing";

export function PublishStep({
  publishing,
  baseVersion,
  onBack,
  onPublished,
  onOutdated,
}: {
  publishing: Publishing;
  baseVersion: number;
  onBack: () => void;
  onPublished: (version: number) => void;
  onOutdated: (message: string) => void;
}) {
  const [note, setNote] = useState("");
  const [noteError, setNoteError] = useState("");
  const [failure, setFailure] = useState("");
  const [confirming, setConfirming] = useState(false);
  const noteField = useRef<HTMLTextAreaElement>(null);
  const version = baseVersion + 1;

  function ask(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    setFailure("");
    if (!note.trim()) {
      setNoteError("Hãy viết vài chữ để mọi người biết lần này có gì mới.");
      noteField.current?.focus();
      return;
    }
    setNoteError("");
    setConfirming(true);
  }
  async function confirm() {
    const outcome = await publishing.publish(note, baseVersion);
    if (!outcome) return;
    setConfirming(false);
    if (outcome.kind === "published") onPublished(outcome.version);
    else if (outcome.kind === "stale")
      onOutdated("Có người vừa phát hành. Hãy kiểm tra lại thay đổi.");
    else if (outcome.kind === "noChanges") onOutdated("Chưa có gì mới để phát hành.");
    // Focus is not moved here: the closing dialog hands it back to its trigger afterwards, so
    // the error is announced instead.
    else if (outcome.kind === "invalid") setNoteError(outcome.message);
    else setFailure(outcome.message);
  }

  return (
    <section aria-labelledby="publish-title" className="mt-8">
      <h2 className="text-2xl font-bold" id="publish-title">
        Phát hành phiên bản {version}
      </h2>
      <p className="text-muted mt-1">
        Ghi chú giúp các quản trị viên khác biết lần phát hành này có gì mới.
      </p>
      <form className="mt-5 grid max-w-2xl gap-2" noValidate onSubmit={ask}>
        <label className="font-semibold" htmlFor="release-note">
          Ghi chú cho lần phát hành này
        </label>
        <textarea
          aria-describedby={noteError ? "release-note-error" : "release-note-hint"}
          aria-invalid={Boolean(noteError)}
          className="border-line bg-paper focus:border-brand rounded-md border px-3 py-2 outline-none"
          id="release-note"
          maxLength={500}
          onChange={(event) => setNote(event.target.value)}
          placeholder="Ví dụ: Bổ sung kiến thức chương Nguyên hàm. Tích phân"
          ref={noteField}
          rows={3}
          value={note}
        />
        {noteError ? (
          <p className="text-danger" id="release-note-error" role="alert">
            {noteError}
          </p>
        ) : (
          <p className="text-muted text-sm" id="release-note-hint">
            Tối đa 500 ký tự. Đã viết {note.length}.
          </p>
        )}
        {failure && (
          <p className="bg-danger-soft text-danger rounded-md p-3" role="alert">
            {failure}
          </p>
        )}
        <div className="mt-3 flex flex-wrap gap-3">
          <button className={secondaryButton} onClick={onBack} type="button">
            Quay lại kiểm tra
          </button>
          <button className={primaryButton} disabled={publishing.sending} type="submit">
            Phát hành
          </button>
        </div>
      </form>
      <AnimatePresence>
        {confirming && (
          <ConfirmDialog
            busy={publishing.sending}
            confirmLabel={`Phát hành phiên bản ${version}`}
            description="Giáo viên sẽ thấy nội dung mới ngay và phiên bản này không sửa được."
            fallbackFocusRef={noteField}
            onCancel={() => setConfirming(false)}
            onConfirm={() => void confirm()}
            title={`Phát hành phiên bản ${version}?`}
          />
        )}
      </AnimatePresence>
    </section>
  );
}
