import { describe, expect, it } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { assessmentAccess } from "./access";

const sessionWith = (permissions: string[]): LoginSession => ({
  accessToken: "test-access-token",
  expiresAt: "2026-10-17T01:00:00Z",
  user: {
    id: "test-user",
    email: "user@example.test",
    avatarUrl: "",
    memberships: [
      {
        workspaceId: "test-workspace",
        workspaceName: "Test",
        workspaceType: "ORGANIZATION",
        roles: ["REVIEWER"],
        permissions,
      },
    ],
  },
});

describe("assessment access", () => {
  it("lets reviewers read without managing", () => {
    expect(assessmentAccess(sessionWith(["ASSESSMENT_REVIEW"]), "test-workspace")).toEqual({
      canRead: true,
      canManage: false,
    });
  });
  it("lets managers read and manage", () => {
    expect(assessmentAccess(sessionWith(["ASSESSMENT_MANAGE"]), "test-workspace")).toEqual({
      canRead: true,
      canManage: true,
    });
  });
  it("does not treat learner read access as configuration access", () => {
    expect(assessmentAccess(sessionWith(["ASSESSMENT_READ"]), "test-workspace").canRead).toBe(
      false,
    );
    expect(assessmentAccess(sessionWith(["ASSESSMENT_MANAGE"]), "other-workspace").canRead).toBe(
      false,
    );
  });
});
