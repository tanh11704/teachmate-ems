// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { BrowserRouter, Route, Routes } from "react-router-dom";
import { AuthContext, type AuthContextValue } from "../../../../../packages/auth/src/AuthContext";
import { ApiError } from "@teachmate/api-client";
import { beforeEach, afterEach, expect, it, vi } from "vitest";
import { EmailVerificationPage } from "./EmailVerificationPage";
let root: Root;
let container: HTMLDivElement;
let auth: AuthContextValue;
beforeEach(() => {
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  window.history.replaceState({}, "", "/verify-email?token=test-only-verification");
  window.sessionStorage.clear();
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
  auth = {
    session: null,
    register: vi.fn(),
    confirmEmail: vi.fn().mockResolvedValue(undefined),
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
  vi.unstubAllGlobals();
});
async function render() {
  await act(async () =>
    root.render(
      <AuthContext.Provider value={auth}>
        <BrowserRouter>
          <Routes>
            <Route path="/verify-email" element={<EmailVerificationPage />} />
            <Route path="/choose-portal" element={<p>Chọn cổng</p>} />
            <Route path="/invitations/accept" element={<p>Nhận lời mời</p>} />
          </Routes>
        </BrowserRouter>
      </AuthContext.Provider>,
    ),
  );
}
async function submit() {
  await act(async () => {
    const field = container.querySelector<HTMLInputElement>("#verification-password")!;
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")!.set!.call(
      field,
      "long-test-password-123",
    );
    field.dispatchEvent(new Event("input", { bubbles: true }));
  });
  await act(async () => {
    container
      .querySelector("form")!
      .dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
  });
}
it("strips the token from the URL and navigates to the portal chooser on success", async () => {
  await render();
  expect(window.location.search).toBe("");
  await submit();
  expect(auth.confirmEmail).toHaveBeenCalledWith(
    "test-only-verification",
    "long-test-password-123",
  );
  expect(window.location.pathname).toBe("/choose-portal");
});
it("returns to a pending invitation after confirmation", async () => {
  window.sessionStorage.setItem("examtwin.pending-invitation", "test-invitation");
  await render();
  await submit();
  expect(window.location.pathname).toBe("/invitations/accept");
});
it("shows the backend 422 error and the resend form", async () => {
  auth.confirmEmail = vi
    .fn()
    .mockRejectedValue(
      new ApiError(422, { code: "INVALID_EMAIL_VERIFICATION", detail: "Liên kết đã hết hạn." }),
    );
  await render();
  await submit();
  expect(container.querySelector('[role="alert"]')?.textContent).toContain("Liên kết đã hết hạn.");
  expect(container.querySelector("#verification-email")).not.toBeNull();
});
it("shows resend directly when the token is missing", async () => {
  window.history.replaceState({}, "", "/verify-email");
  await render();
  expect(container.querySelector("#verification-password")).toBeNull();
  expect(container.querySelector("#verification-email")).not.toBeNull();
});
