import { requestApi } from "@teachmate/api-client";

const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
const root = "/api/v1/marketplace/question-packs";

export type Pack = {
  packId: string;
  packVersion: number;
  title: string;
  subject: string;
  gradeLevel: number | null;
  coverage: string;
  questionCount: number;
  amount: string;
  currency: "VND";
  publishedAt: string;
};

export type Sample = {
  number: number;
  type: "MULTIPLE_CHOICE" | "TRUE_FALSE" | "SHORT_ANSWER" | "ESSAY";
  stem: string;
  choices: string[];
  hasMedia: boolean;
};

export type CatalogPage = { items: Pack[]; hasNext: boolean };
export type PackDetail = {
  pack: Pack;
  licenseTerms: string;
  previewAvailable: boolean;
  samples: Sample[];
};

export function catalogApi(token: string, workspace: string) {
  const headers = { Authorization: `Bearer ${token}`, "X-Tenant-Id": workspace };
  return {
    list: (query: URLSearchParams, signal: AbortSignal) =>
      requestApi<CatalogPage>(baseUrl, `${root}?${query}`, { headers, signal }),
    detail: (packId: string, signal: AbortSignal) =>
      requestApi<PackDetail>(baseUrl, `${root}/${encodeURIComponent(packId)}`, { headers, signal }),
  };
}
