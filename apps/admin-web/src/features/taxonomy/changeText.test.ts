import { expect, it } from "vitest";
import type { DraftChange } from "./api";
import { bySubject, changeSentence, changeSummary } from "./changeText";

function change(overrides: Partial<DraftChange>): DraftChange {
  return {
    subjectId: "math",
    subjectName: "Toán",
    nodeType: "CONCEPT",
    nodeId: "node",
    change: "ADDED",
    nameBefore: null,
    nameAfter: "Cực trị",
    parentNameBefore: null,
    parentNameAfter: "Tính đơn điệu",
    ...overrides,
  };
}

it.each<[Partial<DraftChange>, string]>([
  [{}, "Thêm kiến thức “Cực trị” vào “Tính đơn điệu”"],
  [{ nodeType: "SUBJECT", nameAfter: "Toán", parentNameAfter: null }, "Thêm môn “Toán”"],
  [
    { change: "REMOVED", nameBefore: "Cực trị", nameAfter: null, parentNameBefore: "Bài 1" },
    "Xóa kiến thức “Cực trị” khỏi “Bài 1”",
  ],
  [
    { change: "RENAMED", nodeType: "LESSON", nameBefore: "Cũ", nameAfter: "Mới" },
    "Đổi tên bài “Cũ” thành “Mới”",
  ],
  [
    { change: "MOVED", parentNameBefore: "Bài 1", parentNameAfter: "Bài 2" },
    "Chuyển kiến thức “Cực trị” từ “Bài 1” sang “Bài 2”",
  ],
  [{ change: "REORDERED", nodeType: "CHAPTER" }, "Đổi thứ tự chương “Cực trị”"],
  [{ change: "DESCRIPTION_CHANGED", nodeType: "SUBJECT" }, "Cập nhật thông tin môn “Cực trị”"],
  [{ change: "HIDDEN" }, "Ẩn kiến thức “Cực trị” khỏi giáo viên"],
  [{ change: "RESTORED" }, "Hiện lại kiến thức “Cực trị” cho giáo viên"],
])("describes %o in plain Vietnamese", (overrides, sentence) => {
  expect(changeSentence(change(overrides))).toBe(sentence);
});

it("summarises counts in first-seen order and groups by subject", () => {
  const items = [
    change({}),
    change({ change: "RENAMED", nodeType: "LESSON", nameBefore: "A", nameAfter: "B" }),
    change({ subjectId: "biology", subjectName: "Sinh học" }),
    change({ change: "RENAMED", nodeType: "LESSON", nameBefore: "C", nameAfter: "D" }),
  ];
  expect(changeSummary(items)).toBe("Thêm 2 kiến thức · Đổi tên 2 bài");
  expect(bySubject(items).map((group) => [group.name, group.items.length])).toEqual([
    ["Toán", 3],
    ["Sinh học", 1],
  ]);
});
