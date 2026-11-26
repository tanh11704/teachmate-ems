import emptyImage from "../assessments/assets/publish-empty.png";
import successImage from "../assessments/assets/publish-success.png";

export type AssignmentImage = { src: string; alt: string; width: number; height: number };

/** Decorative illustrations reused from the publish panel; swap files here without code changes. */
export const assignmentImages = {
  emptyAssignments: { src: emptyImage, alt: "", width: 480, height: 307 },
  assignSuccess: { src: successImage, alt: "", width: 480, height: 307 },
} satisfies Record<string, AssignmentImage>;
