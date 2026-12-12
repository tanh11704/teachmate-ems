import { useState, type RefObject } from "react";
import { ConfirmDialog, CountedTextarea, Dialog } from "@teachmate/ui";
import type { ApiError } from "@teachmate/api-client";
import { RIGHTS_BASES, type PublishInput, type ReviewDraft } from "./api";
import {
  Button,
  CoverPreview,
  ErrorNotice,
  SectionTitle,
  card,
  PackTime,
  dialogButtons,
  reviewDenied,
} from "./components";
import { IconInbox, IconSend, IconShieldCheck, IconTag } from "./icons";
import { PriceFields } from "./PriceFields";
import { GradeField } from "./GradeField";
import { formatPrice, priceInput, type PriceForm } from "./pricing";

type Props = {
  draft: ReviewDraft;
  loadCover: (id: string, signal: AbortSignal) => Promise<Blob>;
  publishing: boolean;
  returning: boolean;
  error?: ApiError;
  onPublish: (body: PublishInput) => Promise<void>;
  onReturn: (note: string) => Promise<void>;
  fallbackFocusRef: RefObject<HTMLElement | null>;
};

export function ReviewDetail({
  draft,
  loadCover,
  publishing,
  returning,
  error,
  onPublish,
  onReturn,
  fallbackFocusRef,
}: Props) {
  const [verified, setVerified] = useState<Set<string>>(() => new Set());
  const [price, setPrice] = useState<PriceForm>({
    amount: "",
    currency: "VND",
    licenseTerms: draft.terms,
    changeNote: "",
  });
  const [dialog, setDialog] = useState<"publish" | "return">();
  const [note, setNote] = useState("");
  const [grade, setGrade] = useState("");
  const busy = publishing || returning;
  const allVerified =
    draft.items.length > 0 && draft.items.every((item) => verified.has(item.questionId));
  const input = priceInput(price);
  const ready = allVerified && Boolean(input);
  const rightsError = error?.fieldErrors.some(
    ({ field }) => field === "/verifiedItems" || field.startsWith("/items/"),
  );

  function toggleItem(id: string) {
    setVerified((previous) => {
      const next = new Set(previous);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  return (
    <div className="min-w-0 space-y-4">
      <section
        className={`${card} grid items-start gap-4 sm:grid-cols-[minmax(0,1fr)_minmax(0,1.4fr)]`}
      >
        <CoverPreview loadCover={loadCover} id={draft.coverMediaId} />
        <div className="min-w-0 space-y-2">
          <SectionTitle icon={<IconInbox />}>Gói chờ duyệt</SectionTitle>
          <h3 className="font-display wrap-anywhere text-xl font-bold">{draft.title}</h3>
          <p className="text-muted wrap-anywhere text-sm">
            {draft.subject} · {draft.items.length} câu · Lần lưu {draft.draftRevision}
          </p>
          <p className="wrap-anywhere whitespace-pre-wrap text-sm">{draft.coverage}</p>
          {draft.submittedBy && draft.submittedAt && (
            <p className="text-muted wrap-anywhere text-xs">
              Gửi bởi {draft.submittedBy.displayName} · <PackTime at={draft.submittedAt} />
            </p>
          )}
        </div>
      </section>

      <fieldset disabled={busy} className={`${card} space-y-3`}>
        <div className="flex flex-wrap items-center justify-between gap-2">
          <SectionTitle icon={<IconShieldCheck />}>Xác minh quyền phân phối</SectionTitle>
          <span
            role="status"
            className="bg-brand-soft text-brand rounded-full px-3 py-1 text-xs font-semibold"
          >
            {verified.size}/{draft.items.length} đã xác minh
          </span>
        </div>
        {rightsError && error && <ErrorNotice error={error} denied={reviewDenied} />}
        <Button
          type="button"
          onClick={() =>
            setVerified(new Set(allVerified ? [] : draft.items.map((item) => item.questionId)))
          }
          disabled={!draft.items.length}
          className="w-full sm:w-auto"
        >
          {allVerified ? "Bỏ chọn tất cả" : "Chọn tất cả"}
        </Button>
        <ol className="min-w-0 space-y-2">
          {draft.items.map(({ questionId, version, excerpt, provenance, declaration }, index) => {
            const source = [
              provenance.source,
              provenance.sourceDocument,
              provenance.sourcePage && `trang ${provenance.sourcePage}`,
            ]
              .filter(Boolean)
              .join(" · ");
            return (
              <li
                key={questionId}
                className="border-line wrap-anywhere min-w-0 space-y-2 rounded-xl border p-3 text-sm"
              >
                <div>
                  <p className="font-semibold">{excerpt}</p>
                  <p className="text-muted text-xs">
                    Phiên bản {version}
                    {source ? ` · ${source}` : ""}
                  </p>
                </div>
                <dl className="grid min-w-0 gap-x-3 gap-y-1 sm:grid-cols-[auto_minmax(0,1fr)]">
                  <dt className="text-muted">Căn cứ</dt>
                  <dd>{RIGHTS_BASES[declaration.rightsBasis]}</dd>
                  <dt className="text-muted">Dẫn chứng</dt>
                  <dd>{declaration.evidenceReference}</dd>
                </dl>
                <p className="text-muted text-xs">
                  Khai báo bởi {declaration.declaredBy.displayName} ·{" "}
                  <PackTime at={declaration.declaredAt} />
                </p>
                <label className="hover:bg-brand-soft focus-within:ring-brand has-checked:bg-brand-soft has-disabled:cursor-not-allowed flex cursor-pointer items-start gap-2 rounded-lg px-2 py-2 focus-within:ring-2">
                  <input
                    type="checkbox"
                    checked={verified.has(questionId)}
                    onChange={() => toggleItem(questionId)}
                    className="accent-brand mt-0.5 size-4 shrink-0 cursor-pointer disabled:cursor-not-allowed"
                  />
                  <span>
                    Đã kiểm tra dẫn chứng<span className="sr-only"> câu {index + 1}</span>
                  </span>
                </label>
              </li>
            );
          })}
        </ol>
      </fieldset>

      <fieldset disabled={busy} className={`${card} space-y-3`}>
        <SectionTitle icon={<IconTag />}>Giá và điều khoản</SectionTitle>
        <PriceFields value={price} onChange={setPrice} errors={error?.fieldErrors} />
        <GradeField value={grade} onChange={setGrade} />
      </fieldset>

      {error && !rightsError && <ErrorNotice error={error} denied={reviewDenied} />}
      <div className="flex flex-wrap items-center gap-2 sm:justify-end">
        <Button
          type="button"
          className="w-full sm:w-auto"
          disabled={busy}
          onClick={() => setDialog("return")}
        >
          {returning ? "Đang trả lại…" : "Trả lại bản nháp"}
        </Button>
        <Button
          type="button"
          primary
          className="inline-flex w-full items-center justify-center gap-2 sm:w-auto"
          disabled={!ready || busy}
          onClick={() => setDialog("publish")}
        >
          <IconSend /> {publishing ? "Đang phát hành…" : "Phát hành"}
        </Button>
      </div>
      {dialog === "publish" && input && (
        <ConfirmDialog
          title="Phát hành gói câu hỏi"
          description="Gói sẽ xuất hiện trong catalog đang bán với giá và điều khoản dưới đây."
          confirmLabel="Phát hành"
          pendingLabel="Đang phát hành…"
          busy={publishing}
          fallbackFocusRef={fallbackFocusRef}
          buttonClassName={dialogButtons}
          onCancel={() => setDialog(undefined)}
          onConfirm={() => {
            if (!allVerified || busy) return;
            void onPublish({
              ...input,
              ...(grade ? { gradeLevel: Number(grade) } : {}),
              reviewedDraftRevision: draft.draftRevision,
              verifiedItems: draft.items.map(({ questionId, version }) => ({
                questionId,
                version,
              })),
            }).finally(() => setDialog(undefined));
          }}
        >
          <div className="border-line bg-app wrap-anywhere mt-4 space-y-2 rounded-xl border p-3 text-sm">
            <p className="font-semibold">{draft.title}</p>
            <p className="text-brand font-semibold">
              {draft.items.length} câu · {grade ? `Lớp ${grade}` : "Chưa phân loại"} ·{" "}
              {formatPrice(input.amount)}
            </p>
            <p className="whitespace-pre-wrap">
              {input.licenseTerms.length > 240
                ? `${input.licenseTerms.slice(0, 240)}…`
                : input.licenseTerms}
            </p>
          </div>
        </ConfirmDialog>
      )}
      {dialog === "return" && (
        <Dialog
          title="Trả lại bản nháp"
          busy={returning}
          onClose={() => setDialog(undefined)}
          fallbackFocusRef={fallbackFocusRef}
        >
          <form
            className="space-y-4"
            onSubmit={(event) => {
              event.preventDefault();
              if (!note.trim() || busy) return;
              void onReturn(note.trim()).finally(() => setDialog(undefined));
            }}
          >
            <CountedTextarea
              label="Ghi chú trả lại"
              value={note}
              limit={500}
              onChange={setNote}
              required
              disabled={returning}
            />
            <div className="flex flex-wrap justify-end gap-2">
              <Button
                type="button"
                disabled={returning}
                className="w-full sm:w-auto"
                onClick={() => setDialog(undefined)}
              >
                Hủy
              </Button>
              <Button
                type="submit"
                primary
                disabled={returning || !note.trim()}
                className="w-full sm:w-auto"
              >
                {returning ? "Đang trả lại…" : "Xác nhận trả lại"}
              </Button>
            </div>
          </form>
        </Dialog>
      )}
    </div>
  );
}
