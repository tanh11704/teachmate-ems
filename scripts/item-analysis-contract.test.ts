import { readFileSync } from "node:fs";
import { expect, it } from "vitest";
import YAML from "yaml";

it("preserves the finalized-question event and documents the TM-67 results adapter", () => {
  const event = "attempt.question-result-finalized";
  const fields = [
    "attemptId",
    "questionId",
    "eventVersion",
    "eligible",
    "isCorrect",
    "score",
    "maxScore",
    "finalizedAt",
  ];
  const payloads = YAML.parse(
    readFileSync("contracts/schemas/events/payload-schemas.yaml", "utf8"),
  ) as { schemas: Record<string, unknown> };
  const catalog = YAML.parse(
    readFileSync("contracts/schemas/events/event-catalog.yaml", "utf8"),
  ) as {
    events: { name: string; domain: string; payload: string; consumers: string }[];
  };
  expect(payloads.schemas[event]).toEqual({
    required: fields,
    properties: {
      attemptId: { type: "string", minLength: 1 },
      questionId: { type: "string", minLength: 1 },
      eventVersion: { type: "integer", minimum: 1 },
      eligible: { type: "boolean" },
      isCorrect: { type: "boolean" },
      score: { type: ["number", "null"], minimum: 0 },
      maxScore: { type: ["number", "null"], exclusiveMinimum: 0 },
      finalizedAt: { type: "string", format: "date-time" },
    },
  });
  expect(catalog.events.filter(({ name }) => name === event)).toEqual([
    { name: event, domain: "Assessment", payload: fields.join(", "), consumers: "Question Bank" },
  ]);

  const guidePath = "docs/engineering/assessment-item-analysis.md";
  const guide = readFileSync(guidePath, "utf8");
  expect(guide.split(/\r?\n/)).toContain("## Nối nguồn thật từ TM-67");
});
