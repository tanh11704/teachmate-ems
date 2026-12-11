import { afterEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { packReviewWorkspace, questionPackApi, questionPackReviewApi } from "./api";

afterEach(() => vi.unstubAllGlobals());

it("requires review permission in the platform workspace", () => {
  const session: LoginSession = {
    accessToken: "fixture-token",
    expiresAt: "2026-12-11T09:00:00Z",
    user: {
      id: "reviewer",
      email: "fixture@example.test",
      avatarUrl: "",
      memberships: [
        {
          workspaceId: "org",
          workspaceName: "Tổ chức",
          workspaceType: "ORGANIZATION",
          roles: ["ORG_MANAGER"],
          permissions: ["QUESTION_PACK_REVIEW"],
        },
        {
          workspaceId: "platform",
          workspaceName: "Nền tảng",
          workspaceType: "PLATFORM",
          roles: ["TEACHER"],
          permissions: ["QUESTION_PACK_AUTHOR"],
        },
      ],
    },
  };
  expect(packReviewWorkspace(session)).toBeUndefined();
  session.user.memberships[1].permissions.push("QUESTION_PACK_REVIEW");
  expect(packReviewWorkspace(session)).toBe("platform");
});

it("sends tenant headers, idempotency and revision guards to the marketplace APIs", async () => {
  const fetch = vi
    .fn<(url: string, options: RequestInit) => Promise<Response>>()
    .mockImplementation(
      async () => new Response("{}", { headers: { "Content-Type": "application/json" } }),
    );
  vi.stubGlobal("fetch", fetch);
  const api = questionPackReviewApi("fixture-token", "platform");
  const price = { amount: 99000, currency: "VND", licenseTerms: "Dùng trong lớp." } as const;
  await questionPackApi("fixture-token", "platform").submitForReview("pack", 3);
  await api.publish(
    "pack",
    { ...price, reviewedDraftRevision: 3, verifiedItems: [{ questionId: "q", version: 2 }] },
    "request-key",
  );
  await api.createPriceVersion("pack", 1, price);
  await api.unlist("pack", "Dừng bán.");
  expect(fetch.mock.calls.map(([url]) => new URL(url).pathname + new URL(url).search)).toEqual([
    "/api/v1/marketplace/question-packs/authoring/drafts/pack/review-submissions?expectedDraftRevision=3",
    "/api/v1/marketplace/question-packs/pack/publish",
    "/api/v1/marketplace/question-packs/listings/pack/price-versions?expectedPriceVersion=1",
    "/api/v1/marketplace/question-packs/listings/pack/unlisting",
  ]);
  for (const [, options] of fetch.mock.calls) {
    expect(options.method).toBe("POST");
    expect(options.headers).toMatchObject({
      Authorization: "Bearer fixture-token",
      "X-Tenant-Id": "platform",
    });
  }
  expect(fetch.mock.calls[1][1].headers).toMatchObject({ "Idempotency-Key": "request-key" });
});
