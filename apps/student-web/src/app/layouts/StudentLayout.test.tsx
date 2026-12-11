import { renderToStaticMarkup } from "react-dom/server";
import { MemoryRouter } from "react-router-dom";
import { expect, it } from "vitest";
import { StudentLayout } from "./StudentLayout";

it("renders student navigation", () => {
  const html = renderToStaticMarkup(
    <MemoryRouter>
      <StudentLayout />
    </MemoryRouter>,
  );

  expect(html).toContain("Student");
  expect(html).toContain('href="/assessments"');
  expect(html).toMatch(/<span aria-disabled="true"[^>]*>Tiến độ<\/span>/);
});
