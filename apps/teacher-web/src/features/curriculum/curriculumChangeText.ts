import type { CurriculumChange } from "./api";
import { LEVELS } from "./nodeLabels";

export function curriculumChangeText(change: CurriculumChange): string {
  const label = change.nodeType === "SUBJECT" ? "môn" : LEVELS[change.nodeType].label;
  const name = `“${change.nameAfter ?? change.nameBefore ?? label}”`;
  const before = `“${change.nameBefore ?? change.nameAfter ?? label}”`;
  switch (change.action) {
    case "PREREQUISITE_ADDED":
      return `Thêm “${change.relatedName ?? "kiến thức"}” làm kiến thức cần học trước`;
    case "PREREQUISITE_REMOVED":
      return `Bỏ “${change.relatedName ?? "kiến thức"}” khỏi kiến thức cần học trước`;
    case "CREATED":
      return `Thêm ${label} ${name}${change.parentNameAfter ? ` vào “${change.parentNameAfter}”` : ""}`;
    case "RENAMED":
      return `Đổi tên ${before} thành ${name}`;
    case "DESCRIPTION_CHANGED":
      return `Sửa mô tả ${name}`;
    case "MOVED":
      return `Chuyển ${name} từ “${change.parentNameBefore ?? "vị trí cũ"}” sang “${change.parentNameAfter ?? "vị trí mới"}”`;
    case "REORDERED":
      return `Sắp xếp lại ${name}`;
    case "ARCHIVED":
      return `Ẩn ${name}`;
    case "RESTORED":
      return `Hiện lại ${name}`;
    case "DELETED":
      return `Xóa ${before}`;
    case "SUBJECT_UPDATED":
      return before === name
        ? `Cập nhật thông tin môn ${name}`
        : `Cập nhật thông tin môn: ${before} → ${name}`;
  }
}

const dayFormatter = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
});
const timeFormatter = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh",
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
});

export const changeDay = (iso: string) => dayFormatter.format(new Date(iso));
export const changeTime = (iso: string) => timeFormatter.format(new Date(iso));

export function groupCurriculumChanges(items: CurriculumChange[]) {
  const groups = new Map<string, CurriculumChange[]>();
  for (const item of items) {
    const day = changeDay(item.occurredAt);
    const group = groups.get(day) ?? [];
    group.push(item);
    groups.set(day, group);
  }
  return [...groups.entries()];
}
