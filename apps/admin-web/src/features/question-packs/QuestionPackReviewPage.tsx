import { useRef } from "react";
import {
  Button,
  ErrorNotice,
  PackStatusBadge,
  Pager,
  SectionTitle,
  card,
  PackTime,
  reviewDenied,
} from "./components";
import { IconEyeOff, IconInbox, IconShieldCheck, IconTag } from "./icons";
import { ListingDetail } from "./ListingDetail";
import { ReviewDetail } from "./ReviewDetail";
import { useQuestionPackReview, type QueueTab } from "./useQuestionPackReview";

const TABS = [
  { value: "REVIEW", label: "Chờ duyệt", empty: "Không có gói nào chờ duyệt.", icon: IconInbox },
  { value: "PUBLISHED", label: "Đang bán", empty: "Chưa có gói đang bán.", icon: IconTag },
  { value: "UNLISTED", label: "Đã gỡ", empty: "Chưa có gói đã gỡ.", icon: IconEyeOff },
] satisfies { value: QueueTab; label: string; empty: string; icon: typeof IconInbox }[];

export function QuestionPackReviewPage({
  token,
  workspaceId,
}: {
  token: string;
  workspaceId: string;
}) {
  const state = useQuestionPackReview(token, workspaceId);
  const heading = useRef<HTMLHeadingElement>(null);
  const active = TABS.find(({ value }) => value === state.tab) ?? TABS[0];
  const busy = Boolean(state.pending);
  const queue = state.queue.data;
  const detail = state.detail.data;
  const reviewCount =
    queue && state.page === 0 && state.tab === "REVIEW"
      ? ` (${queue.items.length}${queue.hasNext ? "+" : ""})`
      : "";

  return (
    <section className="[&_dialog_button:focus-visible]:ring-brand min-w-0 space-y-5 [&_dialog_button:enabled:active]:scale-[0.98] [&_dialog_button:enabled]:cursor-pointer [&_dialog_button:focus-visible]:ring-2">
      <header className={card}>
        <p className="text-brand flex items-center gap-2 text-sm font-semibold">
          <IconShieldCheck /> Marketplace · Duyệt nội dung
        </p>
        <h1
          ref={heading}
          tabIndex={-1}
          className="font-display wrap-anywhere focus-visible:outline-brand mt-1 w-fit max-w-full rounded-sm text-2xl font-bold focus-visible:outline-2 focus-visible:outline-offset-4 sm:text-3xl"
        >
          Duyệt và phát hành gói câu hỏi
        </h1>
        <p className="text-muted mt-2 text-sm">
          Xác minh quyền phân phối, định giá và quản lý các gói đã phát hành.
        </p>
      </header>

      <div className="grid min-w-0 items-start gap-4 xl:grid-cols-[minmax(0,1fr)_minmax(0,2.4fr)]">
        <aside className={`${card} space-y-3`}>
          <SectionTitle icon={<active.icon />}>Danh sách gói</SectionTitle>
          <nav
            aria-label="Trạng thái gói"
            className="bg-app grid min-w-0 grid-cols-[minmax(0,1.35fr)_minmax(0,1fr)_minmax(0,.85fr)] gap-1 rounded-xl p-1"
          >
            {TABS.map(({ value, label }) => (
              <Button
                type="button"
                key={value}
                compact
                className="wrap-anywhere"
                aria-pressed={state.tab === value}
                onClick={() => state.changeTab(value)}
                disabled={busy}
              >
                {label}
                {value === "REVIEW" ? reviewCount : ""}
              </Button>
            ))}
          </nav>

          {state.queue.loading && (
            <p role="status" className="text-muted text-sm">
              Đang tải danh sách gói…
            </p>
          )}
          {state.queue.error && (
            <div className="space-y-2">
              <ErrorNotice error={state.queue.error} denied={reviewDenied} />
              <Button type="button" className="w-full" onClick={state.reloadQueue}>
                Tải lại
              </Button>
            </div>
          )}
          {queue?.items.length === 0 && (
            <p className="border-line text-muted flex items-start gap-2 rounded-xl border border-dashed p-3 text-sm">
              <active.icon /> {active.empty}
            </p>
          )}
          {queue && (
            <>
              <ul className="min-w-0 space-y-2">
                {queue.items.map((item) => {
                  const id = "packId" in item ? item.packId : item.id;
                  const status = "status" in item ? item.status : "REVIEW";
                  const at =
                    "publishedAt" in item
                      ? status === "UNLISTED"
                        ? item.unlistedAt || item.publishedAt
                        : item.publishedAt
                      : item.submittedAt;
                  return (
                    <li key={id}>
                      <Button
                        type="button"
                        aria-pressed={state.selected === id}
                        disabled={busy}
                        className="wrap-anywhere w-full space-y-1 whitespace-normal text-left"
                        onClick={() => state.open(id)}
                      >
                        <span className="block">{item.title}</span>
                        <span className="text-muted block text-xs font-medium">
                          {item.subject} · {item.questionCount} câu
                        </span>
                        <span className="text-muted block text-xs font-medium">
                          <PackTime at={at} />
                        </span>
                        <PackStatusBadge status={status} />
                      </Button>
                    </li>
                  );
                })}
              </ul>
              <Pager
                page={state.page}
                hasNext={queue.hasNext}
                change={state.setPage}
                label="Trang danh sách gói"
                disabled={busy}
              />
            </>
          )}
        </aside>

        <div className="min-w-0 space-y-4">
          {state.notice && (
            <p
              role="status"
              className="bg-brand-soft text-brand rounded-xl p-3 text-sm font-semibold"
            >
              {state.notice}
            </p>
          )}
          {state.error && !detail && <ErrorNotice error={state.error} denied={reviewDenied} />}
          {state.detail.loading && (
            <p role="status" className={card}>
              Đang tải chi tiết gói…
            </p>
          )}
          {state.detail.error && (
            <div className={`${card} space-y-2`}>
              <ErrorNotice error={state.detail.error} denied={reviewDenied} />
              <Button type="button" className="w-full sm:w-auto" onClick={state.reloadDetail}>
                Tải lại chi tiết
              </Button>
            </div>
          )}
          {!state.selected && Boolean(queue?.items.length) && (
            <div className={`${card} text-muted flex items-center gap-2 text-sm`}>
              <IconInbox /> Chọn một gói để xem chi tiết.
            </div>
          )}
          {detail?.kind === "review" && (
            <ReviewDetail
              key={detail.draft.id}
              draft={detail.draft}
              loadCover={state.api.cover}
              publishing={state.pending === "publish"}
              returning={state.pending === "return"}
              error={state.error}
              onPublish={(body) => state.publish(detail.draft, body)}
              onReturn={(note) => state.returnToDraft(detail.draft, note)}
              fallbackFocusRef={heading}
            />
          )}
          {detail?.kind === "listing" && (
            <ListingDetail
              key={detail.offer.listing.packId}
              offer={detail.offer}
              loadCover={state.api.cover}
              pricing={state.pending === "price"}
              grading={state.pending === "grade"}
              unlisting={state.pending === "unlist"}
              error={state.error}
              onPrice={(body) => state.reprice(detail.offer, body)}
              onGrade={(grade) => state.setGrade(detail.offer, grade)}
              onUnlist={(reason) => state.unlist(detail.offer, reason)}
              fallbackFocusRef={heading}
            />
          )}
        </div>
      </div>
    </section>
  );
}
