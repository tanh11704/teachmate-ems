// @vitest-environment jsdom
import { act, cleanup, renderHook, waitFor } from "@testing-library/react";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { PlatformSubject, PlatformTree } from "./api";
import { usePlatformCurriculum } from "./usePlatformCurriculum";

const mocks = vi.hoisted(() => ({ subjects: vi.fn(), tree: vi.fn() }));
vi.mock("./api", () => ({
  curriculumApi: () => ({ listPlatformSubjects: mocks.subjects, getPlatformTree: mocks.tree }),
}));

const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const math: PlatformSubject = {
  id: "math",
  name: "Toán",
  gradeLevel: "Lớp 12",
  framework: "GDPT 2018",
  version: 2,
};
const biology: PlatformSubject = { ...math, id: "biology", name: "Sinh học" };
type Props = { tenantId: string; chosenId: string };

function mount(props: Props = { tenantId: "workspace-1", chosenId: "" }) {
  return renderHook((next: Props) => usePlatformCurriculum(session, next.tenantId, next.chosenId), {
    initialProps: props,
  });
}
function treeOf(id: string): PlatformTree {
  return { version: 2, subject: id === "math" ? math : biology, chapters: [] };
}

beforeEach(() => {
  vi.resetAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  mocks.subjects.mockResolvedValue([math, biology]);
  mocks.tree.mockImplementation((id: string) => Promise.resolve(treeOf(id)));
});
afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

it("opens the first subject and ignores a late tree of a subject left behind", async () => {
  const { result, rerender } = mount();
  await waitFor(() => expect(result.current.tree?.subject.id).toBe("math"));
  let resolveLate!: (tree: PlatformTree) => void;
  mocks.tree.mockReturnValueOnce(new Promise<PlatformTree>((resolve) => (resolveLate = resolve)));
  rerender({ tenantId: "workspace-1", chosenId: "biology" });
  expect(result.current.tree).toBeNull();
  expect(result.current.loadingTree).toBe(true);
  const lateSignal: AbortSignal = mocks.tree.mock.calls[1][1];
  rerender({ tenantId: "workspace-1", chosenId: "math" });
  await waitFor(() => expect(result.current.tree?.subject.id).toBe("math"));
  expect(lateSignal.aborted).toBe(true);
  await act(async () => resolveLate(treeOf("biology")));
  expect(result.current.selected?.id).toBe("math");
  expect(result.current.tree?.subject.id).toBe("math");
});

it("never shows subjects of the previous workspace", async () => {
  let resolveOld!: (subjects: PlatformSubject[]) => void;
  mocks.subjects
    .mockReturnValueOnce(new Promise<PlatformSubject[]>((resolve) => (resolveOld = resolve)))
    .mockResolvedValueOnce([biology]);
  const { result, rerender } = mount();
  rerender({ tenantId: "workspace-2", chosenId: "" });
  await waitFor(() => expect(result.current.subjects).toEqual([biology]));
  await act(async () => resolveOld([math]));
  expect(result.current.subjects).toEqual([biology]);
  expect(result.current.selected?.id).toBe("biology");
});

it.each([
  [401, "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.", false],
  [403, "Bạn chưa có quyền xem chương trình chuẩn trong không gian làm việc này.", false],
  [500, "Máy chủ đang bận.", true],
])("explains a %i while listing subjects", async (status, message, canRetry) => {
  mocks.subjects.mockRejectedValue(new ApiError(status, { detail: "Máy chủ đang bận." }));
  const { result } = mount();
  await waitFor(() => expect(result.current.listProblem).toEqual({ message, canRetry }));
  expect(mocks.tree).not.toHaveBeenCalled();
});

it("reloads the subject list when a subject disappeared after a new publication", async () => {
  mocks.tree.mockRejectedValueOnce(new ApiError(404, { code: "CURRICULUM_NOT_FOUND" }));
  const { result } = mount();
  await waitFor(() => expect(result.current.treeProblem?.canRetry).toBe(true));
  expect(result.current.treeProblem?.message).toContain("vừa được cập nhật");
  act(() => result.current.retry());
  await waitFor(() => expect(result.current.tree?.subject.id).toBe("math"));
  expect(mocks.subjects).toHaveBeenCalledTimes(2);
  expect(result.current.treeProblem).toBeNull();
});
