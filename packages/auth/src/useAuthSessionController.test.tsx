// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "./index";
import { useAuthSessionController, type AuthSessionOptions } from "./useAuthSessionController";

const mocks = vi.hoisted(() => ({
  refresh: vi.fn(),
  logout: vi.fn(),
  registration: vi.fn(),
  confirmation: vi.fn(),
}));
vi.mock("./index", async (original) => ({
  ...(await original<typeof import("./index")>()),
  refreshSession: mocks.refresh,
  requestLogout: mocks.logout,
  requestRegistration: mocks.registration,
  confirmEmailVerification: mocks.confirmation,
}));

const hint = "teachmate.session-hint";
const session: LoginSession = {
  accessToken: "token",
  // Realistic access-token lifetime; far-future values overflow setTimeout and fire immediately.
  expiresAt: new Date(Date.now() + 15 * 60_000).toISOString(),
  user: {
    id: "student",
    email: "student@example.test",
    avatarUrl: "",
    memberships: [
      {
        workspaceId: "workspace",
        workspaceName: "Cá nhân",
        workspaceType: "PERSONAL",
        roles: ["STUDENT"],
        permissions: ["PORTAL_ACCESS"],
        portals: ["STUDENT"],
      },
    ],
  },
} as LoginSession;
let container: HTMLDivElement;
let root: Root;
let state: ReturnType<typeof useAuthSessionController>;

function Probe(options: Partial<AuthSessionOptions>) {
  state = useAuthSessionController({
    baseUrl: "https://api.example.test",
    workspace: "STUDENT",
    enforcePortalAccess: false,
    ...options,
  });
  return null;
}
async function render(options: Partial<AuthSessionOptions> = {}) {
  await act(async () => root.render(<Probe {...options} />));
}

// Node's own experimental `localStorage` global can shadow jsdom's, so use an explicit store.
function memoryStorage(): Storage {
  const items = new Map<string, string>();
  return {
    get length() {
      return items.size;
    },
    clear: () => items.clear(),
    getItem: (key) => items.get(key) ?? null,
    key: (index) => Array.from(items.keys())[index] ?? null,
    removeItem: (key) => void items.delete(key),
    setItem: (key, value) => void items.set(key, String(value)),
  };
}

beforeEach(() => {
  vi.clearAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  vi.stubGlobal("localStorage", memoryStorage());
  window.history.replaceState({}, "", "/");
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});

it("skips the startup refresh for a browser that never held a session in this portal", async () => {
  await render();
  expect(mocks.refresh).not.toHaveBeenCalled();
  expect(state.initializing).toBe(false);
  expect(state.auth.session).toBeNull();
});

it("restores a hinted session and keeps the hint", async () => {
  window.localStorage.setItem(hint, "1");
  mocks.refresh.mockResolvedValue(session);
  await render();
  expect(mocks.refresh).toHaveBeenCalledOnce();
  expect(state.auth.session?.user.id).toBe("student");
  expect(window.localStorage.getItem(hint)).toBe("1");
});

it("forgets the hint when the server definitively rejects the refresh", async () => {
  window.localStorage.setItem(hint, "1");
  mocks.refresh.mockRejectedValue(new ApiError(401, { code: "UNAUTHORIZED" }));
  await render();
  expect(state.auth.session).toBeNull();
  expect(window.localStorage.getItem(hint)).toBeNull();
});

it("keeps the hint through a network failure so an outage does not log the user out", async () => {
  window.localStorage.setItem(hint, "1");
  mocks.refresh.mockRejectedValue(new ApiError(0, { code: "NETWORK_ERROR" }));
  await render();
  expect(state.auth.session).toBeNull();
  expect(window.localStorage.getItem(hint)).toBe("1");
});

it("lets the identity hub restore without a hint, then records one", async () => {
  mocks.refresh.mockResolvedValue(session);
  await render({ restoreWithoutHint: true });
  expect(mocks.refresh).toHaveBeenCalledOnce();
  expect(window.localStorage.getItem(hint)).toBe("1");
});

it("clears the hint on a successful logout", async () => {
  window.localStorage.setItem(hint, "1");
  mocks.refresh.mockResolvedValue(session);
  mocks.logout.mockResolvedValue(undefined);
  await render();
  await act(async () => state.auth.logout());
  expect(window.localStorage.getItem(hint)).toBeNull();
});

it("registers without accepting a session or setting the session hint", async () => {
  mocks.registration.mockResolvedValue(undefined);
  await render();
  await act(async () =>
    state.auth.authenticate("register", "student@example.test", "long-test-password-123"),
  );
  expect(mocks.registration).toHaveBeenCalledWith("https://api.example.test", {
    email: "student@example.test",
    password: "long-test-password-123",
    workspace: "STUDENT",
  });
  expect(state.auth.session).toBeNull();
  expect(window.localStorage.getItem(hint)).toBeNull();
});

it("accepts a session only after email confirmation", async () => {
  mocks.confirmation.mockResolvedValue(session);
  await render();
  await act(async () => state.auth.confirmEmail("test-only-token", "long-test-password-123"));
  expect(state.auth.session).toEqual(session);
  expect(window.localStorage.getItem(hint)).toBe("1");
});
