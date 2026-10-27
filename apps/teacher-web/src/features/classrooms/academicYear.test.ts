import { expect, it } from "vitest";
import type { Classroom } from "./api";
import {
  isValidAcademicYear,
  academicYearOptions,
  filterByAcademicYear,
  UNASSIGNED_YEAR,
} from "./academicYear";
const classes = [
  { id: "old", academicYear: "2025-2026", status: "ARCHIVED" },
  { id: "new", academicYear: "2026-2027" },
  { id: "other", academicYear: "2026-2027" },
  { id: "legacy", academicYear: null },
  { id: "unassigned" },
] as Classroom[];
it("validates optional consecutive years", () => {
  for (const value of ["", "  ", "2026-2027", " 1999-2000 "])
    expect(isValidAcademicYear(value)).toBe(true);
  for (const value of ["2026-2028", "26-27", "abcd-efgh", "2026-2026"])
    expect(isValidAcademicYear(value)).toBe(false);
});
it("offers distinct descending years and an unassigned bucket", () => {
  expect(academicYearOptions(classes)).toEqual(["2026-2027", "2025-2026", UNASSIGNED_YEAR]);
  expect(academicYearOptions([])).toEqual([UNASSIGNED_YEAR]);
});
it("filters all, assigned and unassigned while retaining archived classes", () => {
  expect(filterByAcademicYear(classes, "")).toEqual(classes);
  expect(filterByAcademicYear(classes, "2025-2026").map((item) => item.id)).toEqual(["old"]);
  expect(filterByAcademicYear(classes, UNASSIGNED_YEAR).map((item) => item.id)).toEqual([
    "legacy",
    "unassigned",
  ]);
  expect(filterByAcademicYear(classes, "2027-2028")).toEqual([]);
});
