import type { ChangeType, DraftChange, NodeType } from "./api";

const NODE: Record<NodeType, string> = {
  SUBJECT: "môn",
  CHAPTER: "chương",
  LESSON: "bài",
  CONCEPT: "kiến thức",
};
const VERB: Record<ChangeType, string> = {
  ADDED: "Thêm",
  REMOVED: "Xóa",
  RENAMED: "Đổi tên",
  DESCRIPTION_CHANGED: "Cập nhật",
  MOVED: "Chuyển",
  REORDERED: "Đổi thứ tự",
  HIDDEN: "Ẩn",
  RESTORED: "Hiện lại",
  PREREQUISITE_ADDED: "Thêm",
  PREREQUISITE_REMOVED: "Bỏ",
};

/** One plain-language sentence per change; technical ids and codes are never shown. */
export function changeSentence(item: DraftChange) {
  const node = NODE[item.nodeType];
  const name = `“${item.nameAfter ?? item.nameBefore ?? ""}”`;
  switch (item.change) {
    case "ADDED":
      return `Thêm ${node} ${name}${item.parentNameAfter ? ` vào “${item.parentNameAfter}”` : ""}`;
    case "REMOVED":
      return `Xóa ${node} ${name}${item.parentNameBefore ? ` khỏi “${item.parentNameBefore}”` : ""}`;
    case "RENAMED":
      return `Đổi tên ${node} “${item.nameBefore}” thành “${item.nameAfter}”`;
    case "DESCRIPTION_CHANGED":
      return `Cập nhật thông tin ${node} ${name}`;
    case "MOVED":
      return `Chuyển ${node} ${name} từ “${item.parentNameBefore}” sang “${item.parentNameAfter}”`;
    case "REORDERED":
      return `Đổi thứ tự ${node} ${name}`;
    case "HIDDEN":
      return `Ẩn ${node} ${name} khỏi giáo viên`;
    case "RESTORED":
      return `Hiện lại ${node} ${name} cho giáo viên`;
    case "PREREQUISITE_ADDED":
    case "PREREQUISITE_REMOVED":
      return `${VERB[item.change]} quan hệ tiên quyết “${item.relatedName ?? ""}” → ${name}`;
  }
}

/** Counts such as “Thêm 3 kiến thức · Đổi tên 1 bài”, in the order they first appear. */
export function changeSummary(items: DraftChange[]) {
  const counts = new Map<string, { verb: string; node: string; count: number }>();
  for (const item of items) {
    const key = `${item.change}:${item.nodeType}`;
    const entry = counts.get(key) ?? {
      verb: VERB[item.change],
      node:
        item.change === "PREREQUISITE_ADDED" || item.change === "PREREQUISITE_REMOVED"
          ? "quan hệ tiên quyết"
          : NODE[item.nodeType],
      count: 0,
    };
    entry.count += 1;
    counts.set(key, entry);
  }
  return [...counts.values()]
    .map(({ verb, node, count }) => `${verb} ${count} ${node}`)
    .join(" · ");
}

/** Groups changes by subject, keeping the server order inside each subject. */
export function bySubject(items: DraftChange[]) {
  const groups = new Map<string, { id: string; name: string; items: DraftChange[] }>();
  for (const item of items) {
    const group = groups.get(item.subjectId) ?? {
      id: item.subjectId,
      name: item.subjectName,
      items: [],
    };
    group.items.push(item);
    groups.set(item.subjectId, group);
  }
  return [...groups.values()];
}
