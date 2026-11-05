import type { LoginSession } from "@teachmate/auth";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { QuestionTypePreview, type QuestionPreviewDraft } from "./QuestionTypePreview";

const session: LoginSession = {
  accessToken: "token",
  expiresAt: "2026-09-27T14:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};

const answerItems = [
  { itemKey: "A" as const, content: "Phương án A", correct: true },
  { itemKey: "B" as const, content: "Phương án B", correct: false },
  { itemKey: "C" as const, content: "Phương án C", correct: false },
  { itemKey: "D" as const, content: "Phương án D", correct: false },
];

describe("QuestionTypePreview", () => {
  it.each([
    ["MULTIPLE_CHOICE", "Chọn một phương án"],
    ["TRUE_FALSE", "Ý A"],
    ["SHORT_ANSWER", "Nhập từ trái sang phải"],
  ] as const)("renders an interactive %s student preview", (type, expected) => {
    const draft: QuestionPreviewDraft = {
      content: "Nội dung câu hỏi",
      type,
      answerItems,
      shortAnswerMaxLength: type === "SHORT_ANSWER" ? 4 : null,
    };

    const html = renderToStaticMarkup(
      <QuestionTypePreview draft={draft} session={session} workspaceId="workspace" />,
    );

    expect(html).toContain("Góc nhìn học sinh");
    expect(html).toContain("Nội dung câu hỏi");
    expect(html).toContain(expected);
  });
});
