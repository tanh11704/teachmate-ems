// @vitest-environment jsdom
import { act, cleanup, renderHook, waitFor } from "@testing-library/react";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { plain } from "../curriculum/searchText";
import { useConceptOptions, type ConceptSource } from "./useConceptOptions";

const api = vi.hoisted(() => ({
  listSubjects: vi.fn(),
  listPlatformSubjects: vi.fn(),
  getTree: vi.fn(),
  getPlatformTree: vi.fn(),
}));
vi.mock("../curriculum/api", () => ({ curriculumApi: () => ({ ...api }) }));
const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const subject = { id: "math", name: "Toán", status: "ACTIVE" };
const concept = { id: "active", name: "Đạo hàm" };
const tree = {
  subject,
  chapters: [
    {
      name: "Chương 1",
      lessons: [
        {
          name: "Bài 1",
          concepts: [
            { ...concept, status: "ACTIVE" },
            { ...concept, id: "hidden", status: "ARCHIVED" },
          ],
        },
      ],
    },
  ],
};
type Props = { source: ConceptSource; subjectId: string; tenant: string; session: LoginSession };
const initial: Props = { source: "WORKSPACE", subjectId: "", tenant: "w1", session };
function mount() {
  return renderHook((p: Props) => useConceptOptions(p.session, p.tenant, p.source, p.subjectId), {
    initialProps: initial,
  });
}
beforeEach(() => {
  vi.resetAllMocks();
  api.listSubjects.mockResolvedValue([subject, { ...subject, id: "old", status: "ARCHIVED" }]);
  api.listPlatformSubjects.mockResolvedValue([subject]);
  api.getTree.mockResolvedValue(tree);
  api.getPlatformTree.mockResolvedValue({
    subject,
    chapters: [{ name: "Chương 1", lessons: [{ name: "Bài 1", concepts: [concept] }] }],
  });
});
afterEach(cleanup);
it("normalizes Vietnamese accents, case, đ and surrounding whitespace", () => {
  expect(plain("  ĐẠO HÀM  ")).toBe("dao ham");
  expect(plain("Bài học")).toBe(plain("BÀI HỌC"));
});
it.each<ConceptSource>(["WORKSPACE", "PLATFORM"])(
  "normalizes %s and filters inactive workspace nodes",
  async (source) => {
    const { result, rerender } = mount();
    rerender({ ...initial, source });
    expect(result.current.loading).toBe(true);
    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.subjects).toEqual([{ id: "math", name: "Toán" }]);
    expect(result.current.options).toEqual([
      {
        conceptId: "active",
        name: "Đạo hàm",
        subjectName: "Toán",
        chapterName: "Chương 1",
        lessonName: "Bài 1",
        source,
      },
    ]);
    if (source === "WORKSPACE") expect(api.listSubjects).toHaveBeenCalledWith({ status: "ACTIVE" });
  },
);
it.each(["subjects", "concepts"])("reports empty %s", async (level) => {
  if (level === "subjects") api.listSubjects.mockResolvedValue([]);
  else api.getTree.mockResolvedValue({ subject, chapters: [] });
  const { result } = mount();
  await waitFor(() => expect(result.current.empty).toBe(true));
  expect(result.current.error).toBeNull();
});
it.each([401, 403, 404, 500])("handles %i on both list and tree, and retries", async (status) => {
  const failure = new ApiError(status, {});
  api.listSubjects.mockRejectedValueOnce(failure);
  api.getTree.mockRejectedValueOnce(failure);
  const { result } = mount();
  await waitFor(() =>
    expect(result.current.error?.canRetry).toBe(status !== 401 && status !== 403),
  );
  const message =
    status === 401
      ? "hết hạn"
      : status === 403
        ? "chưa có quyền"
        : status === 404
          ? "vừa được cập nhật"
          : "Không tải được";
  expect(result.current.error?.message).toContain(message);
  expect(result.current.empty).toBe(false);
  act(() => result.current.retry());
  expect(result.current.error).toBeNull();
  await waitFor(() => expect(result.current.error?.message).toContain(message));
  expect(result.current.subjects).toHaveLength(1);
  act(() => result.current.retry());
  await waitFor(() => expect(result.current.options).toHaveLength(1));
  expect(result.current.error).toBeNull();
});
it.each(["source", "workspace", "account"])(
  "clears data on %s changes and ignores late lists and trees",
  async (change) => {
    const { result, rerender } = mount();
    await waitFor(() => expect(result.current.options).toHaveLength(1));
    let resolveTree!: (value: typeof tree) => void;
    api.getTree.mockReturnValueOnce(
      new Promise<typeof tree>((resolve) => {
        resolveTree = resolve;
      }),
    );
    act(() => result.current.retry());
    expect(result.current.options).toEqual([]);
    await waitFor(() => expect(api.getTree).toHaveBeenCalledTimes(2));
    const next: Props = { ...initial };
    if (change === "source") next.source = "PLATFORM";
    if (change === "workspace") next.tenant = "w2";
    if (change === "account") next.session = { ...session, user: { ...session.user, id: "other" } };
    api.listSubjects.mockResolvedValue([{ ...subject, id: "other" }]);
    rerender(next);
    expect(result.current.subjects).toEqual([]);
    expect(result.current.options).toEqual([]);
    await waitFor(() => expect(result.current.loading).toBe(false));
    await act(async () => resolveTree({ ...tree, chapters: [] }));
    expect(result.current.options).toHaveLength(1);
    let resolveList!: (value: (typeof subject)[]) => void;
    const readList = next.source === "WORKSPACE" ? api.listSubjects : api.listPlatformSubjects;
    readList.mockReturnValueOnce(
      new Promise<(typeof subject)[]>((resolve) => {
        resolveList = resolve;
      }),
    );
    act(() => result.current.retry());
    rerender({ ...next, tenant: "w3" });
    await waitFor(() => expect(result.current.options).toHaveLength(1));
    await act(async () => resolveList([]));
    expect(result.current.subjects).toHaveLength(1);
    expect(result.current.options).toHaveLength(1);
  },
);

it.each<ConceptSource>(["WORKSPACE", "PLATFORM"])(
  "keeps %s subjects while changing only the tree",
  async (source) => {
    const subjects = [subject, { ...subject, id: "other", name: "Sinh học" }];
    api.listSubjects.mockResolvedValue(subjects);
    api.listPlatformSubjects.mockResolvedValue(subjects);
    const readTree = source === "WORKSPACE" ? api.getTree : api.getPlatformTree;
    const { result, rerender } = mount();
    rerender({ ...initial, source });
    await waitFor(() => expect(result.current.options).toHaveLength(1));
    const previousSubjects = result.current.subjects;
    const calls = api.listSubjects.mock.calls.length + api.listPlatformSubjects.mock.calls.length;
    let resolveLate!: (value: typeof tree) => void;
    readTree.mockReturnValueOnce(
      new Promise<typeof tree>((resolve) => {
        resolveLate = resolve;
      }),
    );
    rerender({ ...initial, source, subjectId: "other" });
    expect(result.current.subjects).toBe(previousSubjects);
    expect(result.current.options).toEqual([]);
    expect(result.current.loading).toBe(true);
    rerender({ ...initial, source, subjectId: "math" });
    await waitFor(() => expect(result.current.options).toHaveLength(1));
    await act(async () => resolveLate({ ...tree, chapters: [] }));
    expect(result.current.options).toHaveLength(1);
    expect(api.listSubjects.mock.calls.length + api.listPlatformSubjects.mock.calls.length).toBe(
      calls,
    );
    expect(readTree.mock.calls.map(([id]) => id)).toEqual(["math", "other", "math"]);
  },
);
