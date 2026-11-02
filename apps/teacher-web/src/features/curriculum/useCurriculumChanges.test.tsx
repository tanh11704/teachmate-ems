// @vitest-environment jsdom
import { act, cleanup, renderHook, waitFor } from "@testing-library/react";
import type { LoginSession } from "@teachmate/auth";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { CurriculumChangePage } from "./api";
import { useCurriculumChanges, type CurriculumHistoryTarget } from "./useCurriculumChanges";

const mocks = vi.hoisted(() => ({ subject: vi.fn(), concept: vi.fn(), factory: vi.fn() }));
vi.mock("./api", () => ({ curriculumApi: mocks.factory }));
const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const emptyPage: CurriculumChangePage = {
  items: [],
  page: 0,
  size: 20,
  totalItems: 0,
  totalPages: 0,
  hasNext: false,
};
type Props = {
  session: LoginSession;
  tenantId: string;
  target: CurriculumHistoryTarget;
  enabled: boolean;
};
const initialProps: Props = {
  session,
  tenantId: "workspace-1",
  target: { nodeType: "SUBJECT", id: "subject-1", name: "Toán" },
  enabled: true,
};
function mount(props = initialProps) {
  return renderHook(
    (next: Props) => useCurriculumChanges(next.session, next.tenantId, next.target, next.enabled),
    { initialProps: props },
  );
}
beforeEach(() => {
  vi.resetAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  mocks.factory.mockImplementation(() => ({
    listSubjectChanges: mocks.subject,
    listConceptChanges: mocks.concept,
  }));
  mocks.subject.mockResolvedValue(emptyPage);
  mocks.concept.mockResolvedValue(emptyPage);
});
afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

it("does not read until enabled and aborts as closing starts", async () => {
  const { result, rerender, unmount } = mount({ ...initialProps, enabled: false });
  expect(mocks.subject).not.toHaveBeenCalled();
  rerender(initialProps);
  await waitFor(() => expect(result.current.data).toEqual(emptyPage));
  const signal: AbortSignal = mocks.subject.mock.calls[0][3];
  rerender({ ...initialProps, enabled: false });
  expect(signal.aborted).toBe(true);
  expect(result.current.data).toEqual(emptyPage);
  expect(result.current.loading).toBe(false);
  rerender(initialProps);
  await waitFor(() => expect(mocks.subject).toHaveBeenCalledTimes(2));
  const reopenedSignal: AbortSignal = mocks.subject.mock.calls[1][3];
  unmount();
  expect(reopenedSignal.aborted).toBe(true);
});

it("changes pages within bounds and cancels an obsolete page request", async () => {
  mocks.subject.mockImplementation((_id: string, page: number) =>
    Promise.resolve({ ...emptyPage, page, totalPages: 2, hasNext: page === 0 }),
  );
  const { result } = mount();
  await waitFor(() => expect(result.current.loading).toBe(false));
  act(() => result.current.previous());
  expect(mocks.subject).toHaveBeenCalledTimes(1);
  const firstSignal: AbortSignal = mocks.subject.mock.calls[0][3];
  act(() => result.current.next());
  await waitFor(() => expect(result.current.data?.page).toBe(1));
  expect(firstSignal.aborted).toBe(true);
  act(() => result.current.next());
  expect(mocks.subject).toHaveBeenCalledTimes(2);
  act(() => result.current.previous());
  await waitFor(() => expect(result.current.data?.page).toBe(0));
});

it.each(["workspace", "target", "subject", "account", "session"] as const)(
  "discards previous data and late responses after changing %s",
  async (kind) => {
    let resolveOld!: (page: CurriculumChangePage) => void;
    mocks.subject
      .mockResolvedValueOnce({ ...emptyPage, hasNext: true, totalPages: 2 })
      .mockReturnValueOnce(
        new Promise<CurriculumChangePage>((resolve) => {
          resolveOld = resolve;
        }),
      );
    const { result, rerender } = mount();
    await waitFor(() => expect(result.current.data?.hasNext).toBe(true));
    act(() => result.current.next());
    const oldSignal: AbortSignal = mocks.subject.mock.calls[1][3];
    const next: Props =
      kind === "workspace"
        ? { ...initialProps, tenantId: "workspace-2" }
        : kind === "target"
          ? { ...initialProps, target: { nodeType: "CONCEPT", id: "concept-1", name: "Ẩn" } }
          : kind === "subject"
            ? { ...initialProps, target: { ...initialProps.target, id: "subject-2" } }
            : kind === "account"
              ? {
                  ...initialProps,
                  session: { ...session, user: { ...session.user, id: "another-teacher" } },
                }
              : { ...initialProps, session: { ...session, accessToken: "refreshed-test" } };
    mocks.subject.mockImplementation((_id: string, page: number) =>
      Promise.resolve({ ...emptyPage, page }),
    );
    rerender(next);
    expect(result.current.data).toBeNull();
    expect(oldSignal.aborted).toBe(true);
    await waitFor(() => expect(result.current.loading).toBe(false));
    const expectedPage = kind === "session" ? 1 : 0;
    expect(kind === "target" ? mocks.concept : mocks.subject).toHaveBeenLastCalledWith(
      next.target.id,
      expectedPage,
      20,
      expect.any(AbortSignal),
    );
    await act(async () => resolveOld({ ...emptyPage, page: 99 }));
    expect(result.current.data?.page).toBe(expectedPage);
    expect(result.current.error).toBe("");
    expect(mocks.factory).toHaveBeenLastCalledWith(expect.any(String), next.session, next.tenantId);
  },
);

it("hides a completed response immediately when switching workspace", async () => {
  const { result, rerender } = mount();
  await waitFor(() => expect(result.current.data).toEqual(emptyPage));
  mocks.subject.mockReturnValue(new Promise(() => undefined));
  rerender({ ...initialProps, tenantId: "workspace-2" });
  expect(result.current.data).toBeNull();
  expect(result.current.loading).toBe(true);
});

it("ignores rejection after closing instead of exposing an abort as a network error", async () => {
  let reject!: (reason: Error) => void;
  mocks.subject.mockReturnValue(
    new Promise((_, fail) => {
      reject = fail;
    }),
  );
  const { result, rerender } = mount();
  rerender({ ...initialProps, enabled: false });
  await act(async () => reject(new Error("aborted")));
  expect(result.current.error).toBe("");
  expect(result.current.loading).toBe(true);
});
