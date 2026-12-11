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
export type DraftSummary = {
  id: string;
  title: string;
  subject: string;
  questionCount: number;
  updatedAt: string;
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
export type PackDraft = Omit<PackDraftInput, "items"> & {
  id: string;
  status: "DRAFT";
  draftRevision: number;
  items: (Pick<Candidate, "questionId" | "version" | "excerpt"> & {
    provenance: { source: string | null; sourceDocument: string | null };
    declaration: {
      rightsBasis: RightsBasis;
      evidenceReference: string;
      declaredBy: string;
      declaredAt: string;
      status: "DECLARED";
    };
  })[];
};
export type Page<T> = { items: T[]; hasNext: boolean };

export function packAuthorWorkspace(session: LoginSession) {
  return session.user.memberships.find(
    ({ workspaceType, workspaceId }) =>
      workspaceType === "PLATFORM" && hasPermission(session, "QUESTION_PACK_AUTHOR", workspaceId),
  )?.workspaceId;
}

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
