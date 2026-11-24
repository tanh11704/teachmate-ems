import type { PublicationBlocker, PublicationBlockerCode, PublicationReadiness } from "./api";

export type PublicationGroup = {
  label: string;
  codes: PublicationBlockerCode[];
};

export const publicationGroups: PublicationGroup[] = [
  {
    label: "Câu hỏi & đáp án",
    codes: ["ASSESSMENT_HAS_NO_ITEMS", "ITEM_NOT_FOUND", "ITEM_NOT_READY", "ITEM_VERSION_OUTDATED"],
  },
  { label: "Bản quyền câu hỏi", codes: ["ITEM_LICENSE_REQUIRED"] },
  { label: "Lịch làm bài", codes: ["WINDOW_ALREADY_CLOSED"] },
  {
    label: "Phản hồi & ma trận",
    codes: [
      "MOCK_FULL_FEEDBACK_BEFORE_CLOSE",
      "FEEDBACK_FROZEN",
      "BLUEPRINT_GENERATION_INCOMPLETE",
      "BLUEPRINT_OUTDATED",
      "ITEMS_CHANGED_AFTER_GENERATION",
    ],
  },
];

/** Where a blocker without an item position can be fixed on the page. */
export const blockerActions: Partial<
  Record<PublicationBlockerCode, { href: string; label: string }>
> = {
  ASSESSMENT_HAS_NO_ITEMS: { href: "#assessment-items", label: "Thêm câu hỏi" },
  WINDOW_ALREADY_CLOSED: { href: "#assessment-schedule", label: "Sửa lịch" },
  MOCK_FULL_FEEDBACK_BEFORE_CLOSE: { href: "#assessment-feedback", label: "Sửa phản hồi" },
  FEEDBACK_FROZEN: { href: "#assessment-feedback", label: "Xem phản hồi" },
  BLUEPRINT_GENERATION_INCOMPLETE: { href: "#assessment-blueprint", label: "Mở ma trận" },
  BLUEPRINT_OUTDATED: { href: "#assessment-blueprint", label: "Mở ma trận" },
  ITEMS_CHANGED_AFTER_GENERATION: { href: "#assessment-blueprint", label: "Mở ma trận" },
};

/** Splits readiness blockers into the checklist groups the panel and the sticky bar show. */
export function summarizeBlockers(blockers: PublicationBlocker[]) {
  const groups = publicationGroups.map((group) => ({
    ...group,
    blockers: blockers.filter((b) => group.codes.includes(b.code)),
  }));
  // Blockers with a code outside the known groups still block publishing.
  const ungrouped = blockers.filter(
    (b) => !publicationGroups.some((g) => g.codes.includes(b.code)),
  );
  const failed = [
    ...groups.filter((g) => g.blockers.length > 0),
    ...(ungrouped.length ? [{ label: "Khác", codes: [], blockers: ungrouped }] : []),
  ];
  const passed = groups.filter((g) => g.blockers.length === 0);
  return { failed, passed, total: groups.length };
}

/** Badge text and tone shared by the publish panel header and the sticky bar. */
export function publicationBadge(readiness: PublicationReadiness | null) {
  const latest = readiness?.latestPublication;
  if (!latest) return { label: "Bản nháp", className: "border-line bg-app" };
  return readiness.hasUnpublishedChanges
    ? {
        label: "Có thay đổi chưa phát hành",
        className: "border-attention bg-attention/20 text-ink",
      }
    : {
        label: `Đã phát hành · bản ${latest.revisionNumber}`,
        className: "border-success/30 bg-success/10 text-success",
      };
}
