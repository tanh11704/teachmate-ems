// @vitest-environment jsdom
import { MemoryRouter } from "react-router-dom";
import { act } from "react";
import { createRoot } from "react-dom/client";
import { expect, it, vi } from "vitest";
import { ParentOnboarding } from "./ParentOnboarding";

it("guides parent linking with the real guardian invitation entry point", async () => {
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  const container = document.createElement("div");
  document.body.append(container);
  const root = createRoot(container);
  try {
    await act(async () =>
      root.render(
        <MemoryRouter>
          <ParentOnboarding />
        </MemoryRouter>,
      ),
    );
    expect(container.querySelector("h1")?.textContent).toBe("Liên kết tài khoản của con");
    expect(container.textContent).toContain("Chưa có học sinh nào được liên kết");
    expect(container.querySelectorAll("ol li")).toHaveLength(2);
    expect(container.querySelector("ol")?.textContent).toContain("TeachMate Student");
    const action = container.querySelector("a");
    expect(action?.getAttribute("href")).toBe("/guardian-links/accept");
    expect(action?.textContent).toContain("Liên kết con");
    expect(container.textContent).not.toContain("86%");
    expect(container.textContent).not.toContain("An đang");
  } finally {
    await act(async () => root.unmount());
    container.remove();
    vi.unstubAllGlobals();
  }
});
