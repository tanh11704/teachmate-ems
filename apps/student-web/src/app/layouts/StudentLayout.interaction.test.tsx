// @vitest-environment jsdom
import { act } from "react";
import { createRoot } from "react-dom/client";
import { MemoryRouter } from "react-router-dom";
import { expect, it, vi } from "vitest";
import { StudentLayout } from "./StudentLayout";
it("opens mobile navigation with logout and marks only the current route active", async () => {
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  const container = document.createElement("div");
  document.body.append(container);
  const root = createRoot(container);
  try {
    await act(async () =>
      root.render(
        <MemoryRouter initialEntries={["/assessments"]}>
          <StudentLayout />
        </MemoryRouter>,
      ),
    );
    const menu = container.querySelector<HTMLButtonElement>(
      '[aria-controls="student-navigation"]',
    )!;
    expect(menu.getAttribute("aria-expanded")).toBe("false");
    await act(async () => menu.click());
    expect(menu.getAttribute("aria-expanded")).toBe("true");
    const nav = container.querySelector("#student-navigation")!;
    expect(nav).not.toBeNull();
    expect(nav.textContent).toContain("Đăng xuất");
    const links = Array.from(nav.querySelectorAll("a"));
    const active = links.filter((link) => link.getAttribute("aria-current") === "page");
    expect(active.map((link) => link.getAttribute("href"))).toEqual(["/assessments"]);
    expect(active[0]?.textContent).toBe("Bài tập");
    expect(nav.querySelector('[aria-disabled="true"]')?.textContent).toBe("Tiến độ");
    expect(
      links.find((link) => link.textContent === "Hôm nay")?.getAttribute("aria-current"),
    ).toBeNull();
  } finally {
    await act(async () => root.unmount());
    container.remove();
    vi.unstubAllGlobals();
  }
});
