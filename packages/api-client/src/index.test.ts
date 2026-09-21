import { afterEach, describe, expect, it, vi } from "vitest";
import { createApiClient } from "./index";

afterEach(() => vi.unstubAllGlobals());

describe("createApiClient", () => {
  it("sends the access token and parses a successful response", async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValue({ ok: true, json: () => Promise.resolve({ id: 1 }) });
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
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue({ ok: false, status: 403 }));

    await expect(
      createApiClient({ baseUrl: "https://api.example.test" }).get("/classes"),
    ).rejects.toThrow("API request failed with status 403");
  });
});
