// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import { QuestionPackReviewPage } from "./QuestionPackReviewPage";
import type { ListingDetail, PriceVersion, ReviewDraft } from "./api";
import { CoverPreview } from "./components";

const mocks = vi.hoisted(() => ({
  reviews: vi.fn(),
  review: vi.fn(),
  returnToDraft: vi.fn(),
  publish: vi.fn(),
  listings: vi.fn(),
  listing: vi.fn(),
  createPriceVersion: vi.fn(),
  setGrade: vi.fn(),
  unlist: vi.fn(),
  cover: vi.fn(),
}));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  questionPackReviewApi: () => mocks,
}));

const time = "2026-12-11T00:00:00Z";
const author = { id: "author-id", displayName: "Nguyễn Mai" };
const reviewer = { id: "reviewer-id", displayName: "Lê Hà" };
const draft: ReviewDraft = {
  id: "draft",
  title: "Đạo hàm lớp 12",
  subject: "Toán",
  coverMediaId: "cover",
  status: "REVIEW",
  draftRevision: 3,
  coverage: "Đạo hàm và ứng dụng",
  terms: "Dùng trong lớp.",
  createdBy: author,
  updatedBy: author,
  submittedBy: author,
  submittedAt: time,
  items: [1, 2].map((index) => ({
    questionId: `q-${index}`,
    version: index,
    excerpt: `Tính đạo hàm của câu ${index}.`,
    provenance: { source: "Giáo trình", sourceDocument: "Toán 12", sourcePage: 13 },
    declaration: {
      status: "DECLARED",
      rightsBasis: "PLATFORM_AUTHORED",
      evidenceReference: `REF-${index}`,
      declaredBy: author,
      declaredAt: time,
    },
  })),
};
const firstPrice: PriceVersion = {
  id: "price-1",
  version: 1,
  amount: 99000,
  currency: "VND",
  licenseType: "STANDARD",
  licenseTerms: "Dùng trong lớp.",
  createdBy: reviewer,
  createdAt: time,
  changeNote: "Giá phát hành",
};
const secondPrice: PriceVersion = {
  ...firstPrice,
  id: "price-2",
  version: 2,
  amount: 120000,
  changeNote: "Cập nhật giá",
  licenseTerms: "Dùng trong trường.",
};
const listing: ListingDetail = {
  listing: {
    packId: "draft",
    packVersion: 1,
    title: "Đạo hàm lớp 12",
    subject: "Toán",
    questionCount: 2,
    coverMediaId: "cover",
    status: "PUBLISHED",
    currentPriceVersion: 2,
    publishedBy: reviewer,
    publishedAt: time,
    updatedAt: time,
  },
  currentPrice: secondPrice,
  priceHistory: [secondPrice, firstPrice],
};
const unlisted: ListingDetail = {
  ...listing,
  listing: {
    ...listing.listing,
    status: "UNLISTED",
    unlistedBy: reviewer,
    unlistedAt: time,
    unlistReason: "Dừng bán",
  },
};

let root: Root;
let container: HTMLDivElement;

beforeEach(() => {
  vi.resetAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  mocks.reviews.mockResolvedValue({
    items: [
      {
        id: draft.id,
        title: draft.title,
        subject: draft.subject,
        questionCount: 2,
        draftRevision: 3,
        submittedBy: author,
        submittedAt: time,
      },
    ],
    hasNext: false,
  });
  mocks.review.mockResolvedValue(draft);
  mocks.listings.mockImplementation(async (status: string) => ({
    items: [status === "UNLISTED" ? unlisted.listing : listing.listing],
    hasNext: false,
  }));
  mocks.listing.mockResolvedValue(listing);
  mocks.publish.mockResolvedValue(listing);
  mocks.returnToDraft.mockResolvedValue({ ...draft, status: "DRAFT" });
  mocks.unlist.mockResolvedValue(unlisted);
  mocks.cover.mockRejectedValue(new ApiError(404, {}));
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});

it("recovers a cover after a failed request and hides it when the source changes", async () => {
  const createObjectURL = vi.fn(() => "blob:cover");
  const revokeObjectURL = vi.fn();
  vi.stubGlobal(
    "URL",
    class extends URL {
      static createObjectURL = createObjectURL;
      static revokeObjectURL = revokeObjectURL;
    },
  );

  await act(async () => root.render(<CoverPreview id="cover" loadCover={mocks.cover} />));
  expect(container.textContent).toContain("Không thể xem trước ảnh bìa");

  const cover = new Blob();
  const refreshedLoader = vi
    .fn()
    .mockResolvedValueOnce(cover)
    .mockImplementationOnce(() => new Promise<Blob>(() => {}));
  await act(async () => root.render(<CoverPreview id="cover" loadCover={refreshedLoader} />));
  expect(container.querySelector('img[src="blob:cover"]')).not.toBeNull();
  expect(createObjectURL).toHaveBeenCalledWith(cover);

  await act(async () => root.render(<CoverPreview id="new-cover" loadCover={refreshedLoader} />));
  expect(container.querySelector('img[src="blob:cover"]')).toBeNull();
  expect(container.textContent).toContain("Đang tải ảnh bìa");
  expect(revokeObjectURL).toHaveBeenCalledWith("blob:cover");
});

const render = () =>
  act(async () =>
    root.render(<QuestionPackReviewPage token="fixture-token" workspaceId="platform" />),
  );
const button = (label: string, parent: ParentNode = container) =>
  [...parent.querySelectorAll("button")].find((element) => element.textContent?.trim() === label)!;
const row = () => [...container.querySelectorAll("aside li button")][0] as HTMLButtonElement;
const openReview = async () => {
  await render();
  await act(async () => row().click());
};
const openListing = async () => {
  await render();
  await act(async () => button("Đang bán").click());
  await act(async () => row().click());
};

it("assigns a grade to a published pack and confirms the change after refresh", async () => {
  await openListing();
  const select = container.querySelector<HTMLSelectElement>("select")!;
  expect(select.value).toBe("");
  expect(button("Lưu khối lớp").disabled).toBe(true);
  const updated = { ...listing, listing: { ...listing.listing, gradeLevel: 10 } };
  mocks.setGrade.mockResolvedValue(updated);
  mocks.listing.mockResolvedValue(updated);
  await act(async () => {
    select.value = "10";
    select.dispatchEvent(new Event("change", { bubbles: true }));
  });
  await act(async () => button("Lưu khối lớp").click());
  expect(mocks.setGrade).toHaveBeenCalledWith(listing.listing.packId, 10);
  expect(container.textContent).toContain("Đã cập nhật khối lớp.");
  expect(container.textContent).toContain("Lớp 10 · 2 câu");
});
function fill(input: HTMLInputElement | HTMLTextAreaElement, value: string) {
  Object.getOwnPropertyDescriptor(Object.getPrototypeOf(input), "value")!.set!.call(input, value);
  input.dispatchEvent(new Event("input", { bubbles: true }));
}

it("covers queue loading, empty, retry and permission denial", async () => {
  let resolve!: (value: { items: []; hasNext: boolean }) => void;
  mocks.reviews.mockReturnValueOnce(
    new Promise((done) => {
      resolve = done;
    }),
  );
  await render();
  expect(container.textContent).toContain("Đang tải danh sách gói");
  await act(async () => resolve({ items: [], hasNext: false }));
  expect(container.textContent).toContain("Không có gói nào chờ duyệt.");
  mocks.listings.mockRejectedValueOnce(new ApiError(500, { detail: "Tạm thời gián đoạn." }));
  await act(async () => button("Đang bán").click());
  expect(container.querySelector('[role="alert"]')?.textContent).toContain("Tạm thời gián đoạn.");
  mocks.listings.mockRejectedValueOnce(new ApiError(403, { code: "ACCESS_DENIED" }));
  await act(async () => button("Tải lại").click());
  expect(container.querySelector('[role="alert"]')?.textContent).toContain(
    "Bạn không có quyền duyệt gói câu hỏi.",
  );
});

it("requires all verification and an exact VND integer, shows field errors and reuses the publish key", async () => {
  await openReview();
  const checks = container.querySelectorAll<HTMLInputElement>('input[type="checkbox"]');
  const amount = container.querySelector<HTMLInputElement>('input[type="number"]')!;
  expect(button("Phát hành").disabled).toBe(true);
  await act(async () => {
    checks[0].click();
    fill(amount, "99000");
  });
  expect(button("Phát hành").disabled).toBe(true);
  await act(async () => button("Chọn tất cả").click());
  await act(async () => fill(amount, "9999.5"));
  expect(button("Phát hành").disabled).toBe(true);
  await act(async () => fill(amount, "99000"));
  expect(button("Phát hành").disabled).toBe(false);

  mocks.publish.mockRejectedValueOnce(
    new ApiError(422, {
      code: "PACK_VALIDATION_ERROR",
      errors: [
        {
          field: "/verifiedItems",
          code: "PACK_RIGHTS_UNVERIFIED",
          message: "Xác minh đủ quyền phân phối.",
        },
      ],
    }),
  );
  await act(async () => button("Phát hành").click());
  const firstDialog = container.querySelector("dialog")!;
  expect(firstDialog.textContent).toContain("99.000");
  expect(firstDialog.textContent).toContain(draft.terms);
  await act(async () => button("Phát hành", firstDialog).click());
  expect(container.querySelector('[role="alert"]')?.textContent).toContain(
    "Xác minh đủ quyền phân phối.",
  );

  let resolve!: (offer: ListingDetail) => void;
  mocks.publish.mockReturnValueOnce(
    new Promise((done) => {
      resolve = done;
    }),
  );
  await act(async () => button("Phát hành").click());
  await act(async () => button("Phát hành", container.querySelector("dialog")!).click());
  expect(button("Đang phát hành…", container.querySelector("dialog")!).disabled).toBe(true);
  expect(mocks.publish.mock.calls[1]).toEqual(mocks.publish.mock.calls[0]);
  expect(mocks.publish).toHaveBeenCalledWith(
    draft.id,
    {
      amount: 99000,
      currency: "VND",
      licenseTerms: draft.terms,
      reviewedDraftRevision: 3,
      verifiedItems: [
        { questionId: "q-1", version: 1 },
        { questionId: "q-2", version: 2 },
      ],
    },
    expect.any(String),
  );
  await act(async () => resolve(listing));
  expect(container.textContent).toContain("Đã phát hành gói câu hỏi.");
  expect(container.textContent).toContain("Lịch sử giá và điều khoản");
});

it("reloads a changed draft rather than keeping verification on a different revision", async () => {
  await openReview();
  await act(async () => button("Chọn tất cả").click());
  await act(async () =>
    fill(container.querySelector<HTMLInputElement>('input[type="number"]')!, "99000"),
  );
  mocks.publish.mockRejectedValueOnce(
    new ApiError(409, {
      code: "PACK_DRAFT_REVISION_CONFLICT",
      detail: "Bản nháp đã thay đổi.",
    }),
  );
  mocks.review.mockResolvedValue({ ...draft, draftRevision: 4 });
  await act(async () => button("Phát hành").click());
  await act(async () => button("Phát hành", container.querySelector("dialog")!).click());
  expect(mocks.review).toHaveBeenCalledTimes(2);
  expect(container.textContent).toContain("Lần lưu 4");
  expect(container.textContent).toContain("0/2 đã xác minh");
  expect(container.textContent).toContain("Bản nháp đã thay đổi.");
});

it("requires a reason when returning to draft and sends the reviewed revision", async () => {
  await openReview();
  await act(async () => button("Trả lại bản nháp").click());
  const dialog = container.querySelector("dialog")!;
  expect(button("Xác nhận trả lại", dialog).disabled).toBe(true);
  await act(async () => fill(dialog.querySelector("textarea")!, "Bổ sung dẫn chứng."));
  await act(async () => button("Xác nhận trả lại", dialog).click());
  expect(mocks.returnToDraft).toHaveBeenCalledWith(draft.id, 3, "Bổ sung dẫn chứng.");
  expect(container.textContent).toContain("Đã trả gói về bản nháp.");
});

it("shows historical prices and the reviewer, and reloads the version after a price conflict", async () => {
  await openListing();
  expect(container.textContent).toContain("120.000");
  expect(container.textContent).toContain("99.000");
  expect(container.textContent).toContain("Lê Hà");
  expect(container.textContent).not.toContain(reviewer.id);
  expect(container.textContent).toContain("07:00");
  expect(button("Lưu phiên bản giá").disabled).toBe(true);
  const form = button("Lưu phiên bản giá").closest("form")!;
  await act(async () => fill(form.querySelectorAll("textarea")[1], "Thay đổi mức giá"));
  mocks.createPriceVersion.mockRejectedValueOnce(
    new ApiError(409, {
      code: "PACK_PRICE_VERSION_CONFLICT",
      detail: "Giá đã thay đổi.",
    }),
  );
  const thirdPrice = { ...secondPrice, version: 3, id: "price-3", amount: 130000 };
  mocks.listing.mockResolvedValue({
    listing: { ...listing.listing, currentPriceVersion: 3 },
    currentPrice: thirdPrice,
    priceHistory: [thirdPrice, ...listing.priceHistory],
  });
  await act(async () => button("Lưu phiên bản giá").click());
  expect(mocks.createPriceVersion).toHaveBeenCalledWith(draft.id, 2, {
    amount: 120000,
    currency: "VND",
    licenseTerms: "Dùng trong trường.",
    changeNote: "Thay đổi mức giá",
  });
  expect(mocks.listing).toHaveBeenCalledTimes(2);
  expect(container.textContent).toContain("Phiên bản giá v3");
  expect(container.textContent).toContain("Giá đã thay đổi.");
});

it("requires an unlist reason, explains license retention and hides forms on an unlisted pack", async () => {
  await openListing();
  await act(async () => button("Gỡ khỏi catalog").click());
  const dialog = container.querySelector("dialog")!;
  expect(dialog.textContent).toContain("Giấy phép đã cấp cho người mua vẫn giữ nguyên hiệu lực");
  expect(button("Xác nhận gỡ", dialog).disabled).toBe(true);
  await act(async () => fill(dialog.querySelector("textarea")!, "Dừng bán"));
  mocks.listing.mockResolvedValue(unlisted);
  await act(async () => button("Xác nhận gỡ", dialog).click());
  expect(mocks.unlist).toHaveBeenCalledWith(draft.id, "Dừng bán");
  expect(mocks.listings).toHaveBeenLastCalledWith("UNLISTED", 0, expect.any(AbortSignal));
  expect(container.textContent).toContain("Gói đã gỡ không thể phát hành lại.");
  expect(container.querySelector("form")).toBeNull();
  expect(button("Gỡ khỏi catalog")).toBeUndefined();
  expect(container.textContent).toContain("Lịch sử giá và điều khoản");
});
