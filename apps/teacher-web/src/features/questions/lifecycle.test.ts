import { describe, expect, it } from "vitest";
import type { Question, QuestionLifecycle, QuestionVisibility } from "./api";
import { availableTransitions, canEditQuestion, type LifecyclePermissions } from "./lifecycle";

const author: LifecyclePermissions = {
  userId: "author",
  canAuthor: true,
  canReview: false,
  canPublish: false,
};
function q(visibility: QuestionVisibility, lifecycle: QuestionLifecycle) {
  return { visibility, lifecycle, authorId: "author" };
}
const targets = (visibility: QuestionVisibility, state: QuestionLifecycle, permissions = author) =>
  availableTransitions(q(visibility, state), permissions).map((transition) => transition.target);

describe("ownership lifecycle actions", () => {
  it("only lets a private author ready or archive their own question", () => {
    expect(targets("PRIVATE", "DRAFT")).toEqual(["READY"]);
    expect(targets("PRIVATE", "READY")).toEqual(["ARCHIVED"]);
    expect(targets("PRIVATE", "ARCHIVED")).toEqual([]);
    expect(targets("PRIVATE", "READY", { ...author, userId: "peer" })).toEqual([]);
    expect(targets("PRIVATE", "DRAFT", { ...author, canAuthor: false })).toEqual([]);
  });
  it("uses review for organization and requires publish to submit platform", () => {
    expect(targets("ORGANIZATION", "DRAFT")).toEqual(["REVIEW"]);
    expect(targets("ORGANIZATION", "READY")).toEqual([]);
    expect(targets("PLATFORM", "DRAFT")).toEqual([]);
    expect(targets("PLATFORM", "DRAFT", { ...author, canPublish: true })).toEqual(["REVIEW"]);
  });
  it("allows an independent reviewer without publish or author permissions", () => {
    const reviewer = { ...author, userId: "reviewer", canAuthor: false, canReview: true };
    expect(targets("PLATFORM", "REVIEW", reviewer)).toEqual(["APPROVED", "DRAFT"]);
    expect(targets("ORGANIZATION", "REVIEW", reviewer)).toEqual(["APPROVED", "DRAFT"]);
    expect(targets("PLATFORM", "REVIEW", { ...reviewer, canReview: false })).toEqual([]);
    expect(targets("PLATFORM", "REVIEW", { ...reviewer, userId: "author" })).toEqual(["DRAFT"]);
    expect(targets("ORGANIZATION", "REVIEW", { ...reviewer, userId: "author" })).toEqual([
      "APPROVED",
      "DRAFT",
    ]);
  });
  it("uses review for organization archive and publish for platform archive", () => {
    expect(targets("PLATFORM", "APPROVED")).toEqual([]);
    expect(targets("PLATFORM", "APPROVED", { ...author, canPublish: true })).toEqual(["ARCHIVED"]);
    expect(targets("ORGANIZATION", "APPROVED", { ...author, canPublish: true })).toEqual([]);
    expect(targets("ORGANIZATION", "APPROVED")).toEqual([]);
    expect(
      targets("ORGANIZATION", "APPROVED", {
        ...author,
        userId: "reviewer",
        canAuthor: false,
        canReview: true,
      }),
    ).toEqual(["ARCHIVED"]);
    expect(targets("PLATFORM", "APPROVED", { ...author, canReview: true })).toEqual([]);
    expect(targets("PLATFORM", "READY", { ...author, canPublish: true })).toEqual([]);
    expect(targets("LICENSED", "APPROVED", { ...author, canPublish: true })).toEqual([]);
  });
  it("disables edits to archived or reviewed shared questions", () => {
    const editable = (visibility: QuestionVisibility, state: QuestionLifecycle) =>
      canEditQuestion(q(visibility, state) as Question);
    expect(editable("PRIVATE", "READY")).toBe(true);
    expect(editable("PRIVATE", "ARCHIVED")).toBe(false);
    expect(editable("ORGANIZATION", "REVIEW")).toBe(false);
    expect(editable("PLATFORM", "APPROVED")).toBe(false);
    expect(editable("PLATFORM", "DRAFT")).toBe(true);
  });
});
