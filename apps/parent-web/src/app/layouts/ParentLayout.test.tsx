import { renderToStaticMarkup } from "react-dom/server";
import { MemoryRouter } from "react-router-dom";
import { expect, it } from "vitest";
import { ParentLayout } from "./ParentLayout";

it("renders parent navigation", () => {
  const html = renderToStaticMarkup(
    <MemoryRouter>
      <ParentLayout />
    </MemoryRouter>,
  );

  expect(html).toContain("Family");
  expect(html).toContain("Lịch học");
  expect(html).toContain("Liên kết con");
  expect(html).toContain("Đăng xuất");
  expect(html).not.toContain("hidden items-center");
});
