import { requestApi, requestApiBlob } from "@teachmate/api-client";
import { hasPermission, type LoginSession } from "@teachmate/auth";

const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
const root = "/api/v1/marketplace/question-packs";

export const RIGHTS_BASES = {
  PLATFORM_AUTHORED: "Nền tảng tự biên soạn",
  LICENSED_FROM_THIRD_PARTY: "Có giấy phép từ bên thứ ba",
  PUBLIC_DOMAIN: "Thuộc phạm vi công cộng",
  CONTRIBUTOR_AGREEMENT: "Có thỏa thuận với người đóng góp",
} as const;

export type RightsBasis = keyof typeof RIGHTS_BASES;
export type DraftStatus = "DRAFT" | "REVIEW";
export type ListingStatus = "PUBLISHED" | "UNLISTED";
export type ActorRef = { id: string; displayName: string };
export const CURRENCIES = { VND: "Đồng Việt Nam (VND)" } as const;
export type Currency = keyof typeof CURRENCIES;
export type DraftSummary = {
  id: string;
  title: string;
  subject: string;
  questionCount: number;
  updatedAt: string;
  status: DraftStatus;
};
export type Candidate = { questionId: string; version: number; excerpt: string; subject: string };
export type PackItemInput = {
  questionId: string;
  version: number;
  rightsBasis: RightsBasis | "";
  evidenceReference: string;
};
export type PackDraftInput = {
  title: string;
  subject: string;
  coverage: string;
  coverMediaId: string;
  terms: string;
  items: PackItemInput[];
};
type PackItem<Actor> = Pick<Candidate, "questionId" | "version" | "excerpt"> & {
  provenance: {
    source?: string | null;
    sourceDocument?: string | null;
    sourceVersion?: string | null;
    sourceExam?: string | null;
    importBatch?: string | null;
    sourcePage?: number | null;
  };
  declaration: {
    rightsBasis: RightsBasis;
    evidenceReference: string;
    declaredBy: Actor;
    declaredAt: string;
    status: "DECLARED" | "VERIFIED";
    verifiedBy?: Actor | null;
    verifiedAt?: string | null;
  };
};
type Draft<Actor> = Omit<PackDraftInput, "items"> & {
  id: string;
  status: DraftStatus;
  draftRevision: number;
  submittedBy?: Actor | null;
  submittedAt?: string | null;
  items: PackItem<Actor>[];
};
export type PackDraft = Draft<string>;
export type ReviewDraft = Draft<ActorRef> & {
  createdBy: ActorRef;
  updatedBy: ActorRef;
};
export type ReviewSummary = Pick<DraftSummary, "id" | "title" | "subject" | "questionCount"> & {
  draftRevision: number;
  submittedBy: ActorRef;
  submittedAt: string;
};
export type Listing = {
  packId: string;
  packVersion: number;
  title: string;
  subject: string;
  gradeLevel?: number | null;
  questionCount: number;
  coverMediaId: string;
  status: ListingStatus;
  currentPriceVersion: number;
  publishedBy: ActorRef;
  publishedAt: string;
  unlistedBy?: ActorRef | null;
  unlistedAt?: string | null;
  unlistReason?: string | null;
  updatedAt: string;
};
export type PriceInput = {
  amount: number;
  currency: Currency;
  licenseTerms: string;
  changeNote?: string;
};
export type PriceVersion = Omit<PriceInput, "changeNote"> & {
  id: string;
  version: number;
  licenseType: "STANDARD";
  changeNote?: string | null;
  createdBy: ActorRef;
  createdAt: string;
};
export type ListingDetail = {
  listing: Listing;
  currentPrice: PriceVersion;
  priceHistory: PriceVersion[];
};
export type PublishInput = PriceInput & {
  gradeLevel?: number;
  reviewedDraftRevision: number;
  verifiedItems: Pick<Candidate, "questionId" | "version">[];
};
export type Page<T> = { items: T[]; hasNext: boolean };

function packWorkspace(
  session: LoginSession,
  permission: "QUESTION_PACK_AUTHOR" | "QUESTION_PACK_REVIEW",
) {
  return session.user.memberships.find(
    ({ workspaceType, workspaceId }) =>
      workspaceType === "PLATFORM" && hasPermission(session, permission, workspaceId),
  )?.workspaceId;
}

export const packAuthorWorkspace = (session: LoginSession) =>
  packWorkspace(session, "QUESTION_PACK_AUTHOR");
export const packReviewWorkspace = (session: LoginSession) =>
  packWorkspace(session, "QUESTION_PACK_REVIEW");

export function questionPackApi(token: string, workspaceId: string) {
  const headers = { Authorization: `Bearer ${token}`, "X-Tenant-Id": workspaceId };
  const read = <T>(path: string, signal: AbortSignal) =>
    requestApi<T>(baseUrl, root + path, { headers, signal });
  return {
    drafts: (page: number, signal: AbortSignal) =>
      read<Page<DraftSummary>>(`/authoring/drafts?page=${page}`, signal),
    candidates: (q: string, page: number, signal: AbortSignal) =>
      read<Page<Candidate>>(
        `/candidates?${new URLSearchParams({ q, page: String(page) })}`,
        signal,
      ),
    draft: (id: string, signal: AbortSignal) => read<PackDraft>(`/authoring/drafts/${id}`, signal),
    submitForReview: (id: string, revision: number) =>
      requestApi<PackDraft>(
        baseUrl,
        `${root}/authoring/drafts/${id}/review-submissions?expectedDraftRevision=${revision}`,
        {
          method: "POST",
          headers,
        },
      ),
    create: (input: PackDraftInput, key: string) =>
      requestApi<PackDraft>(baseUrl, root, {
        method: "POST",
        headers: { ...headers, "Content-Type": "application/json", "Idempotency-Key": key },
        body: JSON.stringify(input),
      }),
    update: (id: string, revision: number, input: PackDraftInput) =>
      requestApi<PackDraft>(
        baseUrl,
        `${root}/authoring/drafts/${id}?expectedDraftRevision=${revision}`,
        {
          method: "PUT",
          headers: { ...headers, "Content-Type": "application/json" },
          body: JSON.stringify(input),
        },
      ),
    upload: (file: File, key: string) => {
      const body = new FormData();
      body.set("file", file);
      return requestApi<{ id: string }>(baseUrl, `${root}/cover-images`, {
        method: "POST",
        headers: { ...headers, "Idempotency-Key": key },
        body,
      });
    },
    cover: (id: string, signal: AbortSignal) =>
      requestApiBlob(baseUrl, `${root}/cover-images/${id}/content`, { headers, signal }),
  };
}

export function questionPackReviewApi(token: string, workspaceId: string) {
  const headers = { Authorization: `Bearer ${token}`, "X-Tenant-Id": workspaceId };
  const read = <T>(path: string, signal: AbortSignal) =>
    requestApi<T>(baseUrl, root + path, { headers, signal });
  const post = <T>(path: string, body: object, key?: string) =>
    requestApi<T>(baseUrl, root + path, {
      method: "POST",
      headers: {
        ...headers,
        "Content-Type": "application/json",
        ...(key ? { "Idempotency-Key": key } : {}),
      },
      body: JSON.stringify(body),
    });
  return {
    reviews: (page: number, signal: AbortSignal) =>
      read<Page<ReviewSummary>>(`/reviews?page=${page}`, signal),
    review: (id: string, signal: AbortSignal) => read<ReviewDraft>(`/reviews/${id}`, signal),
    returnToDraft: (id: string, revision: number, note: string) =>
      post<ReviewDraft>(`/reviews/${id}/returns?expectedDraftRevision=${revision}`, { note }),
    publish: (id: string, body: PublishInput, key: string) =>
      post<ListingDetail>(`/${id}/publish`, body, key),
    listings: (status: ListingStatus, page: number, signal: AbortSignal) =>
      read<Page<Listing>>(`/listings?status=${status}&page=${page}`, signal),
    listing: (id: string, signal: AbortSignal) => read<ListingDetail>(`/listings/${id}`, signal),
    setGrade: (id: string, gradeLevel: number | null) =>
      requestApi<ListingDetail>(baseUrl, `${root}/listings/${id}/grade`, {
        method: "PUT",
        headers: { ...headers, "Content-Type": "application/json" },
        body: JSON.stringify({ gradeLevel }),
      }),
    createPriceVersion: (id: string, version: number, body: PriceInput) =>
      post<ListingDetail>(`/listings/${id}/price-versions?expectedPriceVersion=${version}`, body),
    unlist: (id: string, reason: string) =>
      post<ListingDetail>(`/listings/${id}/unlisting`, { reason }),
    cover: (id: string, signal: AbortSignal) =>
      requestApiBlob(baseUrl, `${root}/reviews/cover-images/${id}/content`, { headers, signal }),
  };
}
