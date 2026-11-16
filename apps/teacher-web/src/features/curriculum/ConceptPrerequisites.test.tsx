// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import type { Concept, ConceptPrerequisites as Links } from "./api";
import { ConceptPrerequisites } from "./ConceptPrerequisites";

const mocks = vi.hoisted(() => ({ get: vi.fn(), add: vi.fn(), remove: vi.fn() }));
vi.mock("./api", () => ({
  curriculumApi: () => ({
    getPrerequisites: mocks.get,
    addPrerequisite: mocks.add,
    removePrerequisite: mocks.remove,
  }),
}));
const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const concepts: Concept[] = ["A", "B", "C", "D"].map((name, i) => ({
  id: name,
  name,
  subjectId: "subject",
  lessonId: "lesson",
  description: null,
  sortOrder: i,
  status: name === "D" ? "ARCHIVED" : "ACTIVE",
  createdAt: "",
  updatedAt: "",
}));
const links: Links = {
  prerequisites: [
    { id: "A", name: "A", status: "ARCHIVED", lessonId: "lesson", lessonName: "Bài" },
  ],
  dependents: [],
};
const navigate = vi.fn();
function panel(canAuthor = true) {
  return render(
    <ConceptPrerequisites
      session={session}
      tenantId="workspace"
      target={{ id: "B", name: "B" }}
      lessons={[{ id: "lesson", name: "Bài", concepts }]}
      canAuthor={canAuthor}
      onNavigate={navigate}
      onClose={vi.fn()}
    />,
  );
}
beforeEach(() => {
  vi.resetAllMocks();
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  mocks.get.mockResolvedValue(links);
  mocks.add.mockResolvedValue(undefined);
  mocks.remove.mockResolvedValue(undefined);
});
afterEach(cleanup);

it("filters the picker, shows archived links and navigates", async () => {
  panel();
  expect(await screen.findByText("đã ẩn")).toBeTruthy();
  expect(screen.getByRole("group", { name: "Bài" })).toBeTruthy();
  expect(screen.getByText("Bài")).toBeTruthy();
  expect(screen.getAllByRole("option").map((o) => o.textContent)).toEqual(["Chọn kiến thức…", "C"]);
  fireEvent.click(screen.getByRole("button", { name: "A" }));
  expect(navigate).toHaveBeenCalledWith(expect.objectContaining({ id: "A" }));
});

it("adds and removes then reloads the lists", async () => {
  panel();
  await screen.findByText("đã ẩn");
  fireEvent.change(screen.getByLabelText("Chọn kiến thức cần học trước"), {
    target: { value: "C" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Thêm tiên quyết" }));
  await waitFor(() => expect(mocks.get).toHaveBeenCalledTimes(2));
  expect(mocks.add).toHaveBeenCalledWith("B", "C");
  expect(await screen.findByText("Đã thêm tiên quyết.")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Xóa tiên quyết A" }));
  await waitFor(() => expect(mocks.get).toHaveBeenCalledTimes(3));
  expect(mocks.remove).toHaveBeenCalledWith("B", "A");
  expect(await screen.findByText("Đã xóa tiên quyết.")).toBeTruthy();
});

it("preserves the server business message on mutation errors", async () => {
  mocks.add.mockRejectedValue(
    new ApiError(409, { detail: "Quan hệ tạo vòng lặp.", code: "CURRICULUM_PREREQUISITE_CYCLE" }),
  );
  panel();
  await screen.findByText("đã ẩn");
  fireEvent.change(screen.getByLabelText("Chọn kiến thức cần học trước"), {
    target: { value: "C" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Thêm tiên quyết" }));
  expect(await screen.findByRole("alert")).toHaveProperty(
    "textContent",
    expect.stringContaining("Quan hệ tạo vòng lặp."),
  );
});

it("offers only viewing without author permission", async () => {
  panel(false);
  await screen.findByText("đã ẩn");
  expect(screen.queryByRole("combobox")).toBeNull();
  expect(screen.queryByRole("button", { name: "Xóa tiên quyết A" })).toBeNull();
});

it("does not show an old workspace response after switching", async () => {
  let resolve: (value: Links) => void = () => {};
  mocks.get.mockImplementationOnce(
    () =>
      new Promise<Links>((done) => {
        resolve = done;
      }),
  );
  const view = panel();
  mocks.get.mockResolvedValue({ prerequisites: [], dependents: [] });
  view.rerender(
    <ConceptPrerequisites
      session={session}
      tenantId="other"
      target={{ id: "B", name: "B" }}
      lessons={[{ id: "lesson", name: "Bài", concepts }]}
      canAuthor={false}
      onNavigate={navigate}
      onClose={vi.fn()}
    />,
  );
  await screen.findAllByText("Chưa có quan hệ.");
  resolve(links);
  await waitFor(() => expect(screen.queryByText("đã ẩn")).toBeNull());
});
