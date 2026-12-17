import type { LoginSession } from "@teachmate/auth";
import { afterEach, expect, it, vi } from "vitest";
import { examSessionApi } from "./api";
import type { CbtTelemetryEvent } from "./telemetry/events";

const session: LoginSession = {
  accessToken: "test-access-token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "test-student", email: "test@example.invalid", avatarUrl: "", memberships: [] },
};

afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
});

it("posts only the event batch in JSON and sends credentials through headers", async () => {
  const attemptId = "test-attempt";
  const questionId = "test-question";
  const occurredAt = "2026-12-04T09:35:00.000Z";
  const events: CbtTelemetryEvent[] = [
    {
      eventId: "00000000-0000-4000-8000-000000000001",
      eventType: "question.opened",
      schemaVersion: 1,
      attemptId,
      questionId,
      occurredAt,
      payload: { attemptId, questionId, index: 1, timestamp: occurredAt },
    },
  ];
  vi.stubEnv("VITE_API_BASE_URL", "http://api.example.test");
  const fetch = vi
    .fn<typeof globalThis.fetch>()
    .mockResolvedValue(new Response(null, { status: 202 }));
  vi.stubGlobal("fetch", fetch);

  await expect(
    examSessionApi(session, "test-tenant").sendTelemetryBatch(events, { keepalive: true }),
  ).resolves.toBeUndefined();
  expect(fetch).toHaveBeenCalledExactlyOnceWith("http://api.example.test/api/v1/telemetry/batch", {
    method: "POST",
    headers: {
      Authorization: "Bearer test-access-token",
      "X-Tenant-Id": "test-tenant",
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ events }),
    keepalive: true,
  });
  const body = fetch.mock.calls[0][1]?.body;
  for (const forbidden of [
    session.accessToken,
    session.user.id,
    session.user.email,
    "test-tenant",
  ]) {
    expect(body).not.toContain(forbidden);
  }
});
