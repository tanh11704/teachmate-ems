import { afterEach, describe, expect, it, vi } from "vitest";
import { createApiClient } from "./index";

afterEach(() => vi.unstubAllGlobals());

describe("createApiClient", () => {
  it("sends the access token and parses a successful response", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      headers: new Headers({ "content-type": "application/json" }),
      json: () =>
        Promise.resolve({
          success: true,
          code: "REQUEST_SUCCEEDED",
          message: "Thành công.",
          data: { id: 1 },
          meta: { timestamp: "2026-09-23T00:00:00Z", correlationId: "request-1" },
        }),
    });
    vi.stubGlobal("fetch", fetchMock);

    const result = await createApiClient({
      baseUrl: "https://api.example.test",
      getAccessToken: () => "test-token",
    }).get<{ id: number }>("/classes");

    expect(result).toEqual({ id: 1 });
    expect(fetchMock).toHaveBeenCalledWith("https://api.example.test/classes", {
      headers: { Authorization: "Bearer test-token" },
    });
  });

  it("rejects an unsuccessful response", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: false,
        status: 403,
        headers: new Headers({ "content-type": "application/problem+json" }),
        json: () =>
          Promise.resolve({
            code: "ACCESS_DENIED",
            detail: "Bạn không có quyền thực hiện thao tác này.",
            correlationId: "request-2",
          }),
      }),
    );

    const request = createApiClient({ baseUrl: "https://api.example.test" }).get("/classes");
    await expect(request).rejects.toThrow("Bạn không có quyền thực hiện thao tác này.");
    await expect(request).rejects.toMatchObject({
      status: 403,
      code: "ACCESS_DENIED",
      correlationId: "request-2",
    });
  });
});
