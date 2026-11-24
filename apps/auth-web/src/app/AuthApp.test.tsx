// @vitest-environment jsdom
import { act } from "react";
import { createRoot } from "react-dom/client";
import { expect, it, vi } from "vitest";
import { AuthApp } from "./AuthApp";

it("replaces the registration heading and intent picker with the mailbox state", async () => {
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  vi.stubGlobal(
    "ResizeObserver",
    class {
      observe() {}
      disconnect() {}
    },
  );
  vi.stubGlobal(
    "fetch",
    vi.fn().mockImplementation(async (url: string) =>
      String(url).endsWith("/auth/refresh")
        ? new Response(JSON.stringify({ code: "INVALID_REFRESH_TOKEN" }), {
            status: 401,
            headers: { "content-type": "application/problem+json" },
          })
        : new Response(JSON.stringify({ success: true, data: { nextStep: "VERIFY_EMAIL" } }), {
            status: 202,
            headers: { "content-type": "application/json" },
          }),
    ),
  );
  window.history.replaceState({}, "", "/register");
  const container = document.createElement("div");
  document.body.append(container);
  const root = createRoot(container);
  try {
    await act(async () => root.render(<AuthApp />));
    expect(container.querySelector('[aria-label="Mục đích sử dụng"]')).not.toBeNull();
    await act(async () => {
      for (const [id, value] of [
        ["auth-email", "teacher@example.test"],
        ["auth-password", "long-test-password-123"],
      ]) {
        const input = container.querySelector<HTMLInputElement>(`#${id}`)!;
        Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")!.set!.call(
          input,
          value,
        );
        input.dispatchEvent(new Event("input", { bubbles: true }));
      }
    });
    await act(async () => {
      container
        .querySelector("form")!
        .dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
    });
    expect(container.querySelector("h2")?.textContent).toBe("Kiểm tra email");
    expect(container.querySelector('[aria-label="Mục đích sử dụng"]')).toBeNull();
    expect(container.querySelector('[role="status"]')?.textContent).toContain(
      "teacher@example.test",
    );
    expect(window.location.pathname).toBe("/register");
    await act(async () => {
      Array.from(container.querySelectorAll("button"))
        .find((button) => button.textContent === "Quay lại đăng nhập")!
        .click();
    });
    expect(container.querySelector("h2")?.textContent).toBe("Đăng nhập TeachMate");
    expect(window.location.pathname).toBe("/login");
  } finally {
    await act(async () => root.unmount());
    container.remove();
    vi.unstubAllGlobals();
  }
});
