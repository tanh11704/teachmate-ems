import { useCallback, useMemo, useRef, useState } from "react";
import {
  questionPackReviewApi,
  type Listing,
  type ListingDetail,
  type ListingStatus,
  type Page,
  type PriceInput,
  type PublishInput,
  type ReviewDraft,
  type ReviewSummary,
} from "./api";
import { asError, useResource } from "./useResource";
import type { ApiError } from "@teachmate/api-client";

export type QueueTab = "REVIEW" | ListingStatus;
type Detail = { kind: "review"; draft: ReviewDraft } | { kind: "listing"; offer: ListingDetail };
type Action = "publish" | "return" | "price" | "unlist" | "grade";

export function useQuestionPackReview(token: string, workspaceId: string) {
  const api = useMemo(() => questionPackReviewApi(token, workspaceId), [token, workspaceId]);
  const [tab, setTab] = useState<QueueTab>("REVIEW");
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<string>();
  const [queueRefresh, setQueueRefresh] = useState(0);
  const [detailRefresh, setDetailRefresh] = useState(0);
  const [pending, setPending] = useState<Action>();
  const [error, setError] = useState<ApiError>();
  const [notice, setNotice] = useState("");
  const running = useRef(false);
  const publishRequest = useRef<{ body: string; key: string } | undefined>(undefined);
  const isReview = tab === "REVIEW";

  const loadQueue = useCallback(
    (signal: AbortSignal): Promise<Page<ReviewSummary | Listing>> =>
      tab === "REVIEW" ? api.reviews(page, signal) : api.listings(tab, page, signal),
    [api, page, tab],
  );
  const loadDetail = useMemo(() => {
    if (!selected) return null;
    return async (signal: AbortSignal): Promise<Detail> =>
      isReview
        ? { kind: "review", draft: await api.review(selected, signal) }
        : { kind: "listing", offer: await api.listing(selected, signal) };
  }, [api, isReview, selected]);
  const queue = useResource(loadQueue, queueRefresh);
  const detail = useResource(loadDetail, detailRefresh);
  const reloadQueue = () => setQueueRefresh((version) => version + 1);
  const reloadDetail = () => setDetailRefresh((version) => version + 1);

  function open(id: string) {
    if (running.current || selected === id) return;
    setError(undefined);
    setNotice("");
    setSelected(id);
  }

  function goTo(next: QueueTab, id?: string) {
    setTab(next);
    setPage(0);
    setSelected(id);
  }

  function changeTab(next: QueueTab) {
    if (running.current || next === tab) return;
    setError(undefined);
    setNotice("");
    goTo(next);
  }

  async function run(action: Action, work: () => Promise<void>) {
    if (running.current) return;
    running.current = true;
    setPending(action);
    setError(undefined);
    setNotice("");
    try {
      await work();
      reloadQueue();
    } catch (cause) {
      const failure = asError(cause);
      setError(failure);
      if (failure.status === 403 && failure.code !== "PACK_SELF_REVIEW_FORBIDDEN") {
        setSelected(undefined);
        reloadQueue();
      }
      if (
        failure.code === "PACK_DRAFT_REVISION_CONFLICT" ||
        failure.code === "PACK_PRICE_VERSION_CONFLICT" ||
        failure.code === "PACK_NOT_IN_REVIEW" ||
        failure.code === "PACK_UNLISTED"
      ) {
        reloadDetail();
        reloadQueue();
      }
    } finally {
      running.current = false;
      setPending(undefined);
    }
  }

  function publish(draft: ReviewDraft, body: PublishInput) {
    return run("publish", async () => {
      const fingerprint = JSON.stringify([draft.id, body]);
      const request =
        publishRequest.current?.body === fingerprint
          ? publishRequest.current
          : { body: fingerprint, key: crypto.randomUUID() };
      publishRequest.current = request;
      const result = await api.publish(draft.id, body, request.key);
      publishRequest.current = undefined;
      goTo(result.listing.status, result.listing.packId);
      setNotice("Đã phát hành gói câu hỏi.");
    });
  }

  function returnToDraft(draft: ReviewDraft, note: string) {
    return run("return", async () => {
      await api.returnToDraft(draft.id, draft.draftRevision, note);
      goTo("REVIEW");
      setNotice("Đã trả gói về bản nháp.");
    });
  }

  function reprice(offer: ListingDetail, input: PriceInput) {
    return run("price", async () => {
      await api.createPriceVersion(offer.listing.packId, offer.listing.currentPriceVersion, input);
      reloadDetail();
      setNotice("Đã tạo phiên bản giá mới.");
    });
  }

  function unlist(offer: ListingDetail, reason: string) {
    return run("unlist", async () => {
      const result = await api.unlist(offer.listing.packId, reason);
      goTo("UNLISTED", result.listing.packId);
      reloadDetail();
      setNotice("Đã gỡ gói khỏi catalog.");
    });
  }

  function setGrade(offer: ListingDetail, grade: number | null) {
    return run("grade", async () => {
      await api.setGrade(offer.listing.packId, grade);
      reloadDetail();
      setNotice("Đã cập nhật khối lớp.");
    });
  }

  return {
    api,
    tab,
    page,
    setPage,
    selected,
    queue,
    detail,
    error,
    notice,
    pending,
    reloadQueue,
    reloadDetail,
    changeTab,
    open,
    publish,
    returnToDraft,
    reprice,
    setGrade,
    unlist,
  };
}
