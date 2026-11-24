// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { beforeEach, afterEach, expect, it, vi } from "vitest";
import { AuthContext, type AuthContextValue } from "./AuthContext";
import { AuthForm } from "./AuthForm";
let root: Root;
let container: HTMLDivElement;
let auth: AuthContextValue;
beforeEach(() => {
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
  auth = {
    session: null,
    register: vi.fn().mockResolvedValue(undefined),
    confirmEmail: vi.fn(),
    resendVerification: vi.fn().mockResolvedValue(undefined),
    authenticate: vi.fn(),
    authenticateWithGoogle: vi.fn(),
    completeAuthorization: vi.fn(),
    logout: vi.fn(),
    reloadSession: vi.fn(),
  };
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.useRealTimers();
  vi.unstubAllGlobals();
});
function input(id: string, value: string) {
  const field = container.querySelector<HTMLInputElement>(id)!;
  Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")!.set!.call(field, value);
  field.dispatchEvent(new Event("input", { bubbles: true }));
}
it("shows a mailbox panel without authenticating and blocks resend during the countdown", async () => {
  vi.useFakeTimers();
  const success = vi.fn();
  const registered = vi.fn();
  await act(async () =>
    root.render(
      <AuthContext.Provider value={auth}>
        <AuthForm
          mode="register"
          onSuccess={success}
          onSwitch={vi.fn()}
          onRegistered={registered}
        />
      </AuthContext.Provider>,
    ),
  );
  await act(async () => {
    input("#auth-email", "teacher@example.test");
    input("#auth-password", "long-test-password-123");
  });
  await act(async () => {
    container
      .querySelector("form")!
      .dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
  });
  expect(auth.register).toHaveBeenCalledWith("teacher@example.test", "long-test-password-123");
  expect(registered).toHaveBeenCalledOnce();
  expect(success).not.toHaveBeenCalled();
  expect(auth.authenticate).not.toHaveBeenCalled();
  expect(container.querySelector('[role="status"]')?.textContent).toContain(
    "Kiểm tra hộp thư teacher@example.test",
  );
  const resend = container.querySelector<HTMLButtonElement>("button")!;
  expect(resend.disabled).toBe(true);
  expect(resend.textContent).toContain("60s");
  // Each tick updates the visible countdown, allowing a resend only after the full interval.
  for (let i = 0; i < 60; i++)
    await act(async () => {
      vi.advanceTimersByTime(1000);
    });
  expect(resend.disabled).toBe(false);
  await act(async () => resend.click());
  expect(auth.resendVerification).toHaveBeenCalledWith("teacher@example.test");
  expect(resend.disabled).toBe(true);
});

it.each(["login", "register"] as const)(
  "keeps verification guidance out of %s error alerts",
  async (mode) => {
    const failure = new Error("Thông tin không hợp lệ.");
    auth.authenticate = vi.fn().mockRejectedValue(failure);
    auth.register = vi.fn().mockRejectedValue(failure);
    await act(async () =>
      root.render(
        <AuthContext.Provider value={auth}>
          <AuthForm mode={mode} onSuccess={vi.fn()} onSwitch={vi.fn()} />
        </AuthContext.Provider>,
      ),
    );
    await act(async () => {
      input("#auth-email", "teacher@example.test");
      input("#auth-password", "long-test-password-123");
    });
    await act(async () => {
      container
        .querySelector("form")!
        .dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
    });
    const alert = container.querySelector('[role="alert"]');
    expect(alert?.textContent).toBe("Thông tin không hợp lệ.");
    expect(alert?.querySelector("a")).toBeNull();
    const helper = container.querySelector('a[href="/verify-email"]');
    if (mode === "login") expect(helper).not.toBeNull();
    else expect(helper).toBeNull();
  },
);

it("uses matching navigation links and omits Google separation when Google is unavailable", async () => {
  const onSwitch = vi.fn();
  await act(async () =>
    root.render(
      <AuthContext.Provider value={auth}>
        <AuthForm mode="login" onSuccess={vi.fn()} onSwitch={onSwitch} switchHref="/register" />
      </AuthContext.Provider>,
    ),
  );
  const verify = container.querySelector<HTMLAnchorElement>('a[href="/verify-email"]')!;
  const register = container.querySelector<HTMLAnchorElement>('a[href="/register"]')!;
  expect(verify.textContent).toBe("Gửi lại email");
  expect(register.textContent).toBe("Đăng ký");
  expect(verify.className).toBe(register.className);
  expect(container.textContent).not.toContain("hoặc");
  await act(async () => register.click());
  expect(onSwitch).toHaveBeenCalledOnce();
  const modified = new MouseEvent("click", { bubbles: true, cancelable: true, ctrlKey: true });
  register.href = "#register";
  register.dispatchEvent(modified);
  expect(modified.defaultPrevented).toBe(false);
  expect(onSwitch).toHaveBeenCalledOnce();
});

it("resizes the Google button with its container and releases the observer", async () => {
  let resize: () => void = () => {};
  const disconnect = vi.fn();
  vi.stubGlobal(
    "ResizeObserver",
    class {
      constructor(callback: () => void) {
        resize = callback;
      }
      observe() {}
      disconnect = disconnect;
    },
  );
  let width = 280;
  vi.spyOn(HTMLElement.prototype, "getBoundingClientRect").mockImplementation(() => ({
    width,
    height: 44,
    x: 0,
    y: 0,
    top: 0,
    left: 0,
    right: width,
    bottom: 44,
    toJSON: () => ({}),
  }));
  const renderButton = vi.fn();
  window.google = { accounts: { id: { initialize: vi.fn(), renderButton } } };
  auth.googleClientId = "test-client-id";
  try {
    await act(async () =>
      root.render(
        <AuthContext.Provider value={auth}>
          <AuthForm mode="login" onSuccess={vi.fn()} onSwitch={vi.fn()} />
        </AuthContext.Provider>,
      ),
    );
    expect(renderButton).toHaveBeenLastCalledWith(
      expect.any(HTMLElement),
      expect.objectContaining({ width: 280 }),
    );
    width = 382;
    resize();
    expect(renderButton).toHaveBeenLastCalledWith(
      expect.any(HTMLElement),
      expect.objectContaining({ width: 382 }),
    );
    width = 600;
    resize();
    expect(renderButton).toHaveBeenLastCalledWith(
      expect.any(HTMLElement),
      expect.objectContaining({ width: 400 }),
    );
    await act(async () => root.render(null));
    expect(disconnect).toHaveBeenCalled();
  } finally {
    delete window.google;
    document.querySelector("script[data-google-identity]")?.remove();
    vi.restoreAllMocks();
  }
});
