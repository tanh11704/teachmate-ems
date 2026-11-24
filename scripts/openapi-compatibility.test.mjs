import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import YAML from "yaml";
import { checkOpenApiCompatibility, contractFingerprint } from "./openapi-compatibility.mjs";

// A fixed fragment of the published 0.17.0 contract, captured before TM-54.
const baseline = JSON.parse(
  readFileSync(new URL("./fixtures/assessment-contract-0.17.0.json", import.meta.url), "utf8"),
);
const current = JSON.parse(
  readFileSync(new URL("./fixtures/assessment-contract-0.18.0.json", import.meta.url), "utf8"),
);
const releasePolicy = YAML.parse(
  readFileSync("contracts/openapi/migrations/approved.yaml", "utf8"),
);
const policy = {
  ...releasePolicy,
  migrations: releasePolicy.migrations.filter((migration) => migration.id === "TM-54"),
};
const approvedChanges = [
  "Breaking OpenAPI change removed POST /assessments",
  "Breaking OpenAPI change added required field ConfigureAssessmentPolicyRequest.type",
  "Breaking OpenAPI change added required field Assessment.type",
  "Breaking OpenAPI change added required field Assessment.status",
  "Breaking OpenAPI change added required field Assessment.ownerId",
];

function compare(mutate = () => {}) {
  const before = structuredClone(baseline);
  const after = structuredClone(current);
  mutate(before, after);
  return checkOpenApiCompatibility(before, after, policy.migrations);
}

describe("approved TM-54 OpenAPI migration", () => {
  it("records only the five human-approved changes and the exact version transition", () => {
    expect(policy.version).toBe(1);
    expect(policy.migrations).toHaveLength(1);
    expect(policy.migrations[0]).toMatchObject({
      id: "TM-54",
      fromVersion: "0.17.0",
      toVersion: "0.18.0",
    });
    expect(policy.migrations[0].changes).toEqual(approvedChanges);
  });

  it("rejects the original five breaking changes without an approval", () => {
    const result = checkOpenApiCompatibility(baseline, current);
    expect(result.failures).toHaveLength(5);
    expect(result.failures).toEqual(expect.arrayContaining(approvedChanges));
    expect(result.appliedMigrations).toEqual([]);
  });

  it("accepts the recorded assessment contract transition with its approved guards", () => {
    expect(compare()).toEqual({ failures: [], appliedMigrations: [{ id: "TM-54", changes: 5 }] });
  });

  it.each([
    ["0.13.0", "0.14.0"],
    ["0.16.0", "0.18.0"],
    ["0.17.0", "0.19.0"],
    ["0.17.0", "0.17.0"],
    ["0.17.0", "0.16.0"],
  ])("does not apply approval to %s -> %s", (from, to) => {
    const result = compare((before, after) => {
      before.info.version = from;
      after.info.version = to;
    });
    expect(result.appliedMigrations).toEqual([]);
    expect(result.failures).toEqual(expect.arrayContaining(approvedChanges));
  });

  it.each(["0.17.0", "0.16.0"])(
    "still rejects an unchanged or decreasing version: %s",
    (version) => {
      const result = compare((_before, after) => {
        after.info.version = version;
      });
      expect(result.failures).toContain(
        "OpenAPI changed without increasing info.version above 0.17.0",
      );
    },
  );

  it("requires a version increase even for a newly added schema", () => {
    const after = structuredClone(current);
    after.components.schemas.Unrelated = { type: "object" };
    expect(checkOpenApiCompatibility(current, after, policy.migrations).failures).toEqual([
      "OpenAPI changed without increasing info.version above 0.18.0",
    ]);
  });

  it("does not treat the approval as a permanent bypass after 0.18.0", () => {
    const after = structuredClone(current);
    after.info.version = "0.19.0";
    delete after.components.schemas.Assessment.properties.ownerId;
    const result = checkOpenApiCompatibility(current, after, policy.migrations);
    expect(result.appliedMigrations).toEqual([]);
    expect(result.failures).toContain("Breaking OpenAPI change removed Assessment.ownerId");
  });

  it("needs no exception when comparing an already migrated contract with itself", () => {
    expect(checkOpenApiCompatibility(current, current, policy.migrations)).toEqual({
      failures: [],
      appliedMigrations: [],
    });
  });

  it("does not exempt removal of an operation elsewhere", () => {
    const result = compare((before) => {
      before.paths["/unrelated"] = { get: { responses: { 200: { description: "Success" } } } };
    });
    expect(result.appliedMigrations).toEqual([{ id: "TM-54", changes: 5 }]);
    expect(result.failures).toEqual(["Breaking OpenAPI change removed GET /unrelated"]);
  });

  it("does not exempt removal of a response on the assessment path", () => {
    const result = compare((_before, after) => {
      delete after.paths["/assessments"].get.responses["200"];
    });
    expect(result.failures).toEqual([
      "Breaking OpenAPI change removed GET /assessments response 200",
    ]);
  });

  it("does not exempt removal of an unrelated schema", () => {
    const result = compare((before) => {
      before.components.schemas.Unrelated = {
        type: "object",
        properties: { title: { type: "string" } },
      };
    });
    expect(result.failures).toEqual(["Breaking OpenAPI change removed schema Unrelated"]);
  });

  it("does not exempt removal of an unrelated property", () => {
    const result = compare((before, after) => {
      before.components.schemas.Unrelated = {
        type: "object",
        properties: { title: { type: "string" } },
      };
      after.components.schemas.Unrelated = { type: "object", properties: {} };
    });
    expect(result.failures).toEqual(["Breaking OpenAPI change removed Unrelated.title"]);
  });

  it("does not exempt another newly required field", () => {
    const result = compare((before, after) => {
      before.components.schemas.Unrelated = {
        type: "object",
        properties: { title: { type: "string" } },
      };
      after.components.schemas.Unrelated = {
        ...before.components.schemas.Unrelated,
        required: ["title"],
      };
    });
    expect(result.failures).toEqual([
      "Breaking OpenAPI change added required field Unrelated.title",
    ]);
  });

  it("rejects removing a property on a guarded assessment schema", () => {
    const result = compare((_before, after) => {
      delete after.components.schemas.Assessment.properties.title;
    });
    expect(result.appliedMigrations).toEqual([]);
    expect(result.failures).toContain("Breaking OpenAPI change removed Assessment.title");
  });

  it.each(["AssessmentType", "AssessmentStatus"])(
    "pins the definition referenced by new fields: %s",
    (schema) => {
      const result = compare((_before, after) => {
        after.components.schemas[schema].enum.push("UNAPPROVED");
      });
      expect(result.appliedMigrations).toEqual([]);
      expect(result.failures).toEqual(expect.arrayContaining(approvedChanges));
    },
  );

  it("pins the removed operation to the old unimplemented stub", () => {
    const result = compare((before) => {
      before.paths["/assessments"].post.requestBody = { required: true, content: {} };
    });
    expect(result.appliedMigrations).toEqual([]);
    expect(result.failures).toContain("Breaking OpenAPI change removed POST /assessments");
  });

  it("requires the complete approved transition rather than a subset", () => {
    const result = compare((before, after) => {
      after.paths["/assessments"].post = before.paths["/assessments"].post;
    });
    expect(result.appliedMigrations).toEqual([]);
    expect(result.failures).toHaveLength(4);
  });

  it("permits compatible additions outside the guarded assessment structures", () => {
    const result = compare((_before, after) => {
      after.paths["/unrelated"] = { get: { responses: { 200: { description: "Success" } } } };
    });
    expect(result.failures).toEqual([]);
    expect(result.appliedMigrations).toEqual([{ id: "TM-54", changes: 5 }]);
  });

  it("fails closed for malformed migration guards", () => {
    const migrations = structuredClone(policy.migrations);
    delete migrations[0].guards[0].afterSha256;
    expect(() => checkOpenApiCompatibility(baseline, current, migrations)).toThrow(
      "Invalid approved OpenAPI migration",
    );
  });

  it("cannot authorize failures using wildcard strings", () => {
    const migrations = structuredClone(policy.migrations);
    migrations[0].changes = ["Breaking OpenAPI change*"];
    const result = checkOpenApiCompatibility(baseline, current, migrations);
    expect(result.appliedMigrations).toEqual([]);
    expect(result.failures).toHaveLength(5);
  });

  it("hashes parsed content independently of object key order", () => {
    expect(contractFingerprint({ type: "string", enum: ["DRAFT", "PUBLISHED"] })).toBe(
      contractFingerprint({ enum: ["DRAFT", "PUBLISHED"], type: "string" }),
    );
    expect(contractFingerprint(undefined)).not.toBe(contractFingerprint(null));
  });
});

describe("first demo release compatibility", () => {
  const before = {
    info: { version: "0.1.0" },
    paths: {
      "/assessments": {
        post: { summary: "Create assessment", responses: { 201: { description: "Created" } } },
      },
    },
  };
  // Historical approval is for exactly 0.33.0; future additive stories must not change this fixture.
  const after = JSON.parse(
    readFileSync(new URL("./fixtures/assessment-first-demo-0.33.0.json", import.meta.url), "utf8"),
  );

  it("accepts only the skeleton creation replacement in the initial release", () => {
    expect(checkOpenApiCompatibility(before, after, releasePolicy.migrations)).toEqual({
      failures: [],
      appliedMigrations: [{ id: "first-demo-release", changes: 1 }],
    });
  });

  it("does not extend the initial approval to a later additive release", () => {
    const changed = structuredClone(after);
    changed.info.version = "0.34.0";
    const result = checkOpenApiCompatibility(before, changed, releasePolicy.migrations);
    expect(result.appliedMigrations).toEqual([]);
    expect(result.failures).toContain("Breaking OpenAPI change removed POST /assessments");
  });

  it("rejects a changed replacement operation", () => {
    const changed = structuredClone(after);
    delete changed.paths["/assessments/{assessmentId}"].put;
    expect(checkOpenApiCompatibility(before, changed, releasePolicy.migrations).failures).toContain(
      "Breaking OpenAPI change removed POST /assessments",
    );
  });

  it("still rejects removal of any other skeleton endpoint", () => {
    const original = structuredClone(before);
    original.paths["/auth/login"] = { post: { responses: { 200: { description: "OK" } } } };
    const changed = structuredClone(after);
    delete changed.paths["/auth/login"].post;
    expect(checkOpenApiCompatibility(original, changed, releasePolicy.migrations).failures).toEqual(
      ["Breaking OpenAPI change removed POST /auth/login"],
    );
  });
});
