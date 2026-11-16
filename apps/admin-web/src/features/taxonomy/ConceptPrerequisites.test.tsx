// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { beforeEach, afterEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import { draftApi, type DraftLesson } from "./api";
import { ConceptPrerequisites } from "./ConceptPrerequisites";

const api = {
  ...draftApi("test", "platform"),
  getPrerequisites: vi.fn(),
  addPrerequisite: vi.fn(),
  removePrerequisite: vi.fn(),
};
const lessons: DraftLesson[] = ["Bài 1", "Bài 2"].map((name, i) => ({
  id: `l${i}`,
  name,
  sortOrder: i,
  concepts: [{ id: `c${i}`, name: "Cùng tên", description: null, status: "ACTIVE", sortOrder: 0 }],
}));
const links = {
  prerequisites: [
    { id: "old", name: "Đã học", status: "ARCHIVED", lessonId: "l0", lessonName: "Bài 1" },
  ],
  dependents: [],
};
const navigate = vi.fn();
let container: HTMLDivElement;
let root: Root;
async function panel() {
  await act(async () =>
    root.render(
      <ConceptPrerequisites
        api={api}
        target={{ id: "target", name: "Đích" }}
        lessons={[
          ...lessons,
          {
            id: "l2",
            name: "Bài 3",
            sortOrder: 2,
            concepts: [
              { id: "target", name: "Đích", status: "ACTIVE", sortOrder: 0, description: null },
            ],
          },
        ]}
        canAuthor
        onNavigate={navigate}
        onClose={vi.fn()}
      />,
    ),
  );
}
beforeEach(() => {
  vi.resetAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  api.getPrerequisites.mockResolvedValue(links);
  api.addPrerequisite.mockResolvedValue(undefined);
  api.removePrerequisite.mockResolvedValue(undefined);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});
async function click(label: string) {
  await act(async () =>
    [...container.querySelectorAll("button")]
      .find((b) => b.textContent === label || b.getAttribute("aria-label") === label)!
      .click(),
  );
}

it("groups duplicate names by lesson, shows lesson labels, and navigates", async () => {
  await panel();
  expect(container.textContent).toContain("đã ẩn");
  expect(container.querySelector('optgroup[label="Bài 1"]')).toBeTruthy();
  expect(container.querySelector('optgroup[label="Bài 2"]')).toBeTruthy();
  expect(container.textContent).toContain("Bài 1");
  await click("Đã học");
  expect(navigate).toHaveBeenCalledWith(expect.objectContaining({ id: "old" }));
});

it("reloads after writes and announces success", async () => {
  await panel();
  expect(container.textContent).toContain("đã ẩn");
  await act(async () => {
    const select = container.querySelector("select")!;
    select.value = "c1";
    select.dispatchEvent(new Event("change", { bubbles: true }));
  });
  await click("Thêm tiên quyết");
  expect(container.querySelector('[role="status"]')?.textContent).toBe("Đã thêm tiên quyết.");
  expect(api.addPrerequisite).toHaveBeenCalledWith("target", "c1");
  await click("Xóa tiên quyết Đã học");
  expect(container.querySelector('[role="status"]')?.textContent).toBe("Đã xóa tiên quyết.");
  expect(api.getPrerequisites).toHaveBeenCalledTimes(3);
});

it("shows the server error without changing the relation", async () => {
  api.removePrerequisite.mockRejectedValue(
    new ApiError(409, { code: "CURRICULUM_PREREQUISITE_CYCLE", detail: "Không thể thay đổi." }),
  );
  await panel();
  expect(container.textContent).toContain("đã ẩn");
  await click("Xóa tiên quyết Đã học");
  expect(container.textContent).toContain("Không thể thay đổi.");
  expect(api.getPrerequisites).toHaveBeenCalledTimes(1);
});
