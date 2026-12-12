// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { CatalogContent } from "./QuestionPackCatalogPage";
import type { Pack } from "./api";

const pack: Pack = {
  packId: "33333333-3333-4333-8333-333333333333",
  packVersion: 1,
  title: "Ôn tập đạo hàm",
  subject: "Toán",
  gradeLevel: null,
  coverage: "Ứng dụng đạo hàm",
  questionCount: 1,
  amount: "99000",
  currency: "VND",
  publishedAt: "2026-12-04T00:00:00Z",
};

function open(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route
          path="/question-packs/:packId?"
          element={<CatalogContent token="fixture" workspace="teacher-workspace" />}
        />
      </Routes>
    </MemoryRouter>,
  );
}

function success(data: object) {
  return Response.json({ success: true, data });
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe("question pack catalog", () => {
  it("filters with the teacher workspace and preserves filters when returning from the preview", async () => {
    const calls: string[] = [];
    const fetchMock = vi.fn(async (input: string) => {
      calls.push(input);
      return new URL(input).pathname.endsWith(pack.packId)
        ? success({ pack, licenseTerms: "Dùng trong lớp", previewAvailable: false, samples: [] })
        : success({ items: [pack], hasNext: false });
    });
    vi.stubGlobal("fetch", fetchMock);
    const user = userEvent.setup();
    open("/question-packs");
    await screen.findByRole("link", { name: "Xem chi tiết Ôn tập đạo hàm" });
    expect(screen.getByText(/Chưa phân loại · 1 câu/)).toBeTruthy();
    await user.type(screen.getByLabelText("Môn học"), "Toán");
    await user.selectOptions(screen.getByLabelText("Khối lớp"), "UNCLASSIFIED");
    await user.type(screen.getByLabelText("Độ phủ chương trình"), "Đạo hàm");
    await user.type(screen.getByLabelText("Giá đến (đ)"), "100000");
    await user.click(screen.getByRole("button", { name: "Áp dụng bộ lọc" }));
    await user.click(await screen.findByRole("link", { name: "Xem chi tiết Ôn tập đạo hàm" }));
    expect(await screen.findByText("Gói quá nhỏ để xem trước.")).toBeTruthy();
    await user.click(screen.getByRole("link", { name: /Về catalog/ }));
    await screen.findByRole("link", { name: "Xem chi tiết Ôn tập đạo hàm" });

    expect(calls).toHaveLength(4);
    const filtered = new URL(calls[1]!);
    expect(Object.fromEntries(filtered.searchParams)).toEqual({
      subject: "Toán",
      grade: "UNCLASSIFIED",
      coverage: "Đạo hàm",
      maxPrice: "100000",
    });
    expect(calls[3]).toBe(calls[1]);
    expect(fetchMock).toHaveBeenCalledWith(
      expect.any(String),
      expect.objectContaining({
        headers: expect.objectContaining({ "X-Tenant-Id": "teacher-workspace" }),
      }),
    );
  });

  it("shows the redacted preview and attachment notice", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () =>
        success({
          pack: { ...pack, gradeLevel: 10, questionCount: 20 },
          licenseTerms: "Dùng trong lớp",
          previewAvailable: true,
          samples: [
            {
              number: 1,
              type: "MULTIPLE_CHOICE",
              stem: "Tính đạo hàm",
              choices: ["x", "2x"],
              hasMedia: true,
            },
          ],
        }),
      ),
    );
    open(`/question-packs/${pack.packId}`);
    expect(await screen.findByText("Tính đạo hàm")).toBeTruthy();
    expect(screen.getByText("2x")).toBeTruthy();
    expect(screen.getByText(/Lớp 10/)).toBeTruthy();
    expect(screen.getByText(/Đã ẩn đáp án/)).toBeTruthy();
    expect(screen.getByText(/Đã ẩn tệp đính kèm/)).toBeTruthy();
    expect(screen.queryByRole("img")).toBeNull();
  });

  it("renders permission denial from the API", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(
        async () =>
          new Response(JSON.stringify({ detail: "Bạn không có quyền xem catalog gói câu hỏi." }), {
            status: 403,
            headers: { "Content-Type": "application/problem+json" },
          }),
      ),
    );
    open("/question-packs");
    expect((await screen.findByRole("alert")).textContent).toContain("Bạn không có quyền");
    expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull();
  });
});
