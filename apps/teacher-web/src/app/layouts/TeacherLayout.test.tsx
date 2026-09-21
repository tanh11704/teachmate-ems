import { renderToStaticMarkup } from "react-dom/server";
import { MemoryRouter } from "react-router-dom";
import { expect, it } from "vitest";
import { TeacherLayout } from "./TeacherLayout";

it("renders teacher navigation", () => {
  const html = renderToStaticMarkup(
    <MemoryRouter>
      <TeacherLayout />
    </MemoryRouter>,
  );

  expect(html).toContain("Educator");
  expect(html).toContain("Ngân hàng câu hỏi");
});
