import { useState, type RefObject } from "react";
import { ConfirmDialog, CountedTextarea } from "@teachmate/ui";
import type { ApiError } from "@teachmate/api-client";
import type { ListingDetail as ListingOffer, PriceInput } from "./api";
import {
  Button,
  CoverPreview,
  ErrorNotice,
  PackStatusBadge,
  SectionTitle,
  card,
  PackTime,
  dialogButtons,
  reviewDenied,
} from "./components";
import { IconEyeOff, IconHistory, IconTag } from "./icons";
import { PriceFields } from "./PriceFields";
import { GradeField } from "./GradeField";
import { formatPrice, priceInput, type PriceForm } from "./pricing";

type Props = {
  offer: ListingOffer;
  loadCover: (id: string, signal: AbortSignal) => Promise<Blob>;
  pricing: boolean;
  grading: boolean;
  unlisting: boolean;
  error?: ApiError;
  onPrice: (input: PriceInput) => Promise<void>;
  onGrade: (grade: number | null) => Promise<void>;
  onUnlist: (reason: string) => Promise<void>;
  fallbackFocusRef: RefObject<HTMLElement | null>;
};

export function ListingDetail({
  offer,
  loadCover,
  pricing,
  grading,
  unlisting,
  error,
  onPrice,
  onGrade,
  onUnlist,
  fallbackFocusRef,
}: Props) {
  const { listing, currentPrice, priceHistory } = offer;
  const [price, setPrice] = useState<PriceForm>({
    amount: String(currentPrice.amount),
    currency: currentPrice.currency,
    licenseTerms: currentPrice.licenseTerms,
    changeNote: "",
  });
  const [confirmUnlist, setConfirmUnlist] = useState(false);
  const [reason, setReason] = useState("");
  const [grade, setGrade] = useState<string>();
  const input = priceInput(price, true);
  const busy = pricing || unlisting || grading;
  const savedGrade = listing.gradeLevel?.toString() ?? "";
  const selectedGrade = grade ?? savedGrade;
  const published = listing.status === "PUBLISHED";

  return (
    <div className="min-w-0 space-y-4">
      <section className={`${card} space-y-4`}>
        <div className="grid min-w-0 items-start gap-4 sm:grid-cols-[minmax(0,1fr)_minmax(0,1.4fr)]">
          <CoverPreview loadCover={loadCover} id={listing.coverMediaId} />
          <div className="min-w-0 space-y-2">
            <div className="flex flex-wrap items-center gap-2">
              <SectionTitle icon={<IconTag />}>Giá hiện tại</SectionTitle>
              <PackStatusBadge status={listing.status} />
            </div>
            <h3 className="font-display wrap-anywhere text-xl font-bold">{listing.title}</h3>
            <p className="text-muted wrap-anywhere text-sm">
              {listing.subject} ·{" "}
              {listing.gradeLevel == null ? "Chưa phân loại" : `Lớp ${listing.gradeLevel}`} ·{" "}
              {listing.questionCount} câu
            </p>
            <p className="text-brand font-display wrap-anywhere text-3xl font-bold tabular-nums tracking-tight">
              {formatPrice(currentPrice.amount)}
            </p>
            <p className="text-muted text-xs font-medium">Phiên bản giá v{currentPrice.version}</p>
            <p className="text-muted wrap-anywhere text-xs">
              Phát hành bởi {listing.publishedBy.displayName} ·{" "}
              <PackTime at={listing.publishedAt} />
            </p>
          </div>
        </div>
        <div className="bg-app wrap-anywhere rounded-xl p-3 text-sm">
          <p className="font-semibold">Điều khoản sử dụng</p>
          <p className="mt-1 whitespace-pre-wrap">{currentPrice.licenseTerms}</p>
        </div>
        {published && (
          <form
            className="grid min-w-0 items-end gap-3 sm:grid-cols-[minmax(0,1fr)_auto]"
            onSubmit={(event) => {
              event.preventDefault();
              if (busy || selectedGrade === savedGrade) return;
              void onGrade(selectedGrade ? Number(selectedGrade) : null);
            }}
          >
            <GradeField value={selectedGrade} onChange={setGrade} disabled={busy} />
            <Button
              type="submit"
              className="min-h-11 w-full"
              disabled={busy || selectedGrade === savedGrade}
            >
              {grading ? "Đang lưu…" : "Lưu khối lớp"}
            </Button>
          </form>
        )}
        {!published && (
          <div className="border-line wrap-anywhere space-y-1 border-t pt-3 text-sm">
            <p className="font-semibold">Gói đã gỡ không thể phát hành lại.</p>
            {listing.unlistedBy && listing.unlistedAt && (
              <p className="text-muted text-xs">
                Gỡ bởi {listing.unlistedBy.displayName} · <PackTime at={listing.unlistedAt} />
              </p>
            )}
            {listing.unlistReason && <p className="whitespace-pre-wrap">{listing.unlistReason}</p>}
          </div>
        )}
      </section>

      <section className={`${card} space-y-3`}>
        <SectionTitle icon={<IconHistory />}>Lịch sử giá và điều khoản</SectionTitle>
        <ol className="min-w-0 space-y-2">
          {priceHistory.map((entry) => (
            <li
              key={entry.id}
              className="border-line wrap-anywhere min-w-0 space-y-1.5 rounded-lg border p-3 text-sm"
            >
              <div className="flex min-w-0 flex-wrap items-center gap-2">
                <span className="bg-brand-soft text-brand rounded-full px-2 py-1 text-xs font-semibold">
                  v{entry.version}
                </span>
                <span className="font-semibold tabular-nums">{formatPrice(entry.amount)}</span>
                {entry.version === currentPrice.version && (
                  <span className="text-muted text-xs">Hiện tại</span>
                )}
              </div>
              <p className="text-muted text-xs">
                {entry.createdBy.displayName} · <PackTime at={entry.createdAt} />
              </p>
              {entry.changeNote && <p className="whitespace-pre-wrap">{entry.changeNote}</p>}
              <details className="min-w-0">
                <summary className="text-brand hover:bg-brand-soft focus-visible:ring-brand/30 cursor-pointer rounded-md px-2 py-1 font-medium focus-visible:ring-4 active:opacity-75">
                  Xem điều khoản v{entry.version}
                </summary>
                <p className="bg-app wrap-anywhere mt-1 whitespace-pre-wrap rounded-lg p-3">
                  {entry.licenseTerms}
                </p>
              </details>
            </li>
          ))}
        </ol>
      </section>

      {error && <ErrorNotice error={error} denied={reviewDenied} />}
      {published && (
        <>
          <form
            className={card}
            onSubmit={(event) => {
              event.preventDefault();
              if (input && !busy) void onPrice(input);
            }}
          >
            <fieldset disabled={busy} className="min-w-0 space-y-3">
              <SectionTitle icon={<IconTag />}>Tạo phiên bản giá mới</SectionTitle>
              <PriceFields
                value={price}
                onChange={setPrice}
                requireNote
                errors={error?.fieldErrors}
              />
              <Button type="submit" primary disabled={busy || !input} className="w-full sm:w-auto">
                {pricing ? "Đang lưu giá…" : "Lưu phiên bản giá"}
              </Button>
            </fieldset>
          </form>
          <section className={`${card} border-l-danger/50 space-y-3 border-l-2`}>
            <SectionTitle icon={<IconEyeOff />}>Ngừng bán gói</SectionTitle>
            <p className="text-muted text-sm">Gỡ gói khỏi catalog sẽ dừng các lượt mua mới.</p>
            <Button
              type="button"
              danger
              disabled={busy}
              className="inline-flex w-full items-center justify-center gap-2 sm:w-auto"
              onClick={() => setConfirmUnlist(true)}
            >
              <IconEyeOff /> {unlisting ? "Đang gỡ…" : "Gỡ khỏi catalog"}
            </Button>
          </section>
        </>
      )}
      {confirmUnlist && (
        <ConfirmDialog
          title="Gỡ khỏi catalog"
          description="Giấy phép đã cấp cho người mua vẫn giữ nguyên hiệu lực. Gói sẽ dừng bán và không thể phát hành lại."
          confirmLabel="Xác nhận gỡ"
          pendingLabel="Đang gỡ…"
          busy={unlisting}
          warning
          confirmDisabled={!reason.trim()}
          buttonClassName={dialogButtons}
          fallbackFocusRef={fallbackFocusRef}
          onCancel={() => setConfirmUnlist(false)}
          onConfirm={() => {
            if (!reason.trim() || busy) return;
            void onUnlist(reason.trim()).finally(() => setConfirmUnlist(false));
          }}
        >
          <div className="mt-4">
            <CountedTextarea
              label="Lý do gỡ"
              value={reason}
              limit={500}
              onChange={setReason}
              required
              disabled={unlisting}
            />
          </div>
        </ConfirmDialog>
      )}
    </div>
  );
}
