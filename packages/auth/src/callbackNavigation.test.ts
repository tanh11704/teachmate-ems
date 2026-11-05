import { expect, it } from "vitest";
import { callbackDestination } from "./callbackNavigation";
it.each([
  ["/", "/"],
  ["/classrooms?code=ABCD2345", "/classrooms?code=ABCD2345"],
  ["https://untrusted.example/classrooms", "/"],
  ["//untrusted.example/classrooms", "/"],
  ["/\\untrusted.example/classrooms", "/"],
])("keeps callback destination %s on the application origin", (path, expected) => {
  expect(callbackDestination(path, "https://student.example.test")).toBe(expected);
});
