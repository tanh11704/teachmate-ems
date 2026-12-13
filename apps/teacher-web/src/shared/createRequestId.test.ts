import { afterEach, expect, it, vi } from "vitest";
import { createRequestId } from "./createRequestId";

afterEach(() => vi.unstubAllGlobals());

it("uses Web Crypto bytes for version 4 UUIDs when randomUUID is unavailable", () => {
  const getRandomValues = vi
    .fn<(bytes: Uint8Array) => Uint8Array>()
    .mockImplementationOnce((bytes) => bytes.fill(0xff))
    .mockImplementationOnce((bytes) => bytes.fill(0));
  vi.stubGlobal("crypto", { getRandomValues });

  expect(createRequestId()).toBe("ffffffff-ffff-4fff-bfff-ffffffffffff");
  expect(createRequestId()).toBe("00000000-0000-4000-8000-000000000000");
  expect(getRandomValues).toHaveBeenCalledTimes(2);
});
