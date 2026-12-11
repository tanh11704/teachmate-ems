import { expect, it } from "vitest";
import { attempts, dateTime, duration } from "./format";

it("shows the deadline in Vietnam time including a local date rollover", () => {
  const deadline = dateTime("2026-12-03T19:30:00Z");
  expect(deadline).toContain("02:30");
  expect(deadline).toContain("4 thg 12, 2026");
});

it.each([
  [0, "Không giới hạn thời gian"],
  [59, "59 giây"],
  [60, "1 phút"],
  [3599, "59 phút"],
  [3600, "1 giờ"],
  [5460, "1 giờ 31 phút"],
])("formats a policy duration of %s seconds", (value, expected) => {
  expect(duration(value)).toBe(expected);
});

it("formats remaining and maximum attempts", () => {
  expect(attempts(2, 3)).toBe("Còn 2/3 lượt");
  expect(attempts(0, 3)).toBe("Còn 0/3 lượt");
});
