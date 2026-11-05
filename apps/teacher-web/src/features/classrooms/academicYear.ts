import type { Classroom } from "./api";
export const UNASSIGNED_YEAR = "unassigned";
export function isValidAcademicYear(value: string): boolean {
  const year = value.trim();
  return (
    !year ||
    (/^[0-9]{4}-[0-9]{4}$/.test(year) && Number(year.slice(5)) === Number(year.slice(0, 4)) + 1)
  );
}
export function academicYearOptions(classrooms: Classroom[]): string[] {
  return [
    ...new Set(
      classrooms.map((item) => item.academicYear).filter((year): year is string => Boolean(year)),
    ),
  ]
    .sort()
    .reverse()
    .concat(UNASSIGNED_YEAR);
}
export function filterByAcademicYear(classrooms: Classroom[], filter: string): Classroom[] {
  return classrooms.filter(
    (item) =>
      !filter || (filter === UNASSIGNED_YEAR ? !item.academicYear : item.academicYear === filter),
  );
}
