import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";

const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export type DraftSubject = {
  id: string;
  name: string;
  gradeLevel: string;
  framework: string | null;
  status: "ACTIVE" | "ARCHIVED";
};
export type DraftConcept = {
  id: string;
  name: string;
  description: string | null;
  sortOrder: number;
  status: "ACTIVE" | "ARCHIVED";
};
export type DraftLesson = { id: string; name: string; sortOrder: number; concepts: DraftConcept[] };
export type DraftChapter = { id: string; name: string; sortOrder: number; lessons: DraftLesson[] };
export type DraftTree = { subject: DraftSubject; chapters: DraftChapter[] };
export type PrerequisiteSource = "WORKSPACE" | "PLATFORM";
export type ConceptLink = {
  id: string;
  name: string;
  status: DraftConcept["status"];
  lessonId: string;
  lessonName: string;
  subjectId?: string;
  subjectName?: string;
  subjectGradeLevel?: string;
  subjectStatus?: DraftSubject["status"];
  source?: PrerequisiteSource;
};
export type ConceptPrerequisites = { prerequisites: ConceptLink[]; dependents: ConceptLink[] };

export type NodeType = "SUBJECT" | "CHAPTER" | "LESSON" | "CONCEPT";
export type ChangeType =
  | "ADDED"
  | "RENAMED"
  | "DESCRIPTION_CHANGED"
  | "MOVED"
  | "REORDERED"
  | "HIDDEN"
  | "RESTORED"
  | "REMOVED"
  | "PREREQUISITE_ADDED"
  | "PREREQUISITE_REMOVED";
export type DraftChange = {
  subjectId: string;
  subjectName: string;
  nodeType: NodeType;
  nodeId: string;
  change: ChangeType;
  nameBefore: string | null;
  nameAfter: string | null;
  parentNameBefore: string | null;
  parentNameAfter: string | null;
  relatedNodeId?: string | null;
  relatedName?: string | null;
};
export type DraftChanges = { baseVersion: number; items: DraftChange[] };
export type Release = {
  id: string;
  version: number;
  note: string;
  publishedBy: string;
  publishedAt: string;
};
export type ReleasePage = { items: Release[]; hasNext: boolean; totalItems: number };

/** The draft lives in the platform workspace; admins edit it with the regular curriculum API. */
export function platformWorkspaceId(session: LoginSession) {
  return (
    session.user.memberships.find((membership) => membership.workspaceType === "PLATFORM")
      ?.workspaceId ?? null
  );
}

export function draftApi(token: string, tenantId: string) {
  const headers = { Authorization: `Bearer ${token}`, "X-Tenant-Id": tenantId };
  const read = <T>(path: string, signal: AbortSignal) =>
    requestApi<T>(baseUrl, `/api/v1/curriculum${path}`, { headers, signal });
  const write = <T>(method: "POST" | "PATCH" | "PUT" | "DELETE", path: string, body?: unknown) =>
    requestApi<T>(baseUrl, `/api/v1/curriculum${path}`, {
      method,
      headers: {
        ...headers,
        "Content-Type": "application/json",
        ...(method === "POST" ? { "Idempotency-Key": crypto.randomUUID() } : {}),
      },
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    });
  return {
    getPrerequisites: (id: string, signal: AbortSignal) =>
      read<ConceptPrerequisites>(`/concepts/${id}/prerequisites`, signal),
    addPrerequisite: (id: string, prerequisiteId: string) =>
      write<void>("POST", `/concepts/${id}/prerequisites`, { prerequisiteId }),
    removePrerequisite: (id: string, prerequisiteId: string) =>
      write<void>("DELETE", `/concepts/${id}/prerequisites/${prerequisiteId}`),
    listSubjects: (signal: AbortSignal) => read<DraftSubject[]>("/subjects?status=ACTIVE", signal),
    getTree: (subjectId: string, signal: AbortSignal) =>
      read<DraftTree>(`/subjects/${subjectId}/tree`, signal),
    addTopic: (subjectId: string, parentId: string | null, name: string) =>
      write("POST", `/subjects/${subjectId}/topics`, { parentId, name }),
    renameTopic: (id: string, name: string) => write("PATCH", `/topics/${id}`, { name }),
    addConcept: (lessonId: string, name: string) =>
      write("POST", `/topics/${lessonId}/concepts`, { name }),
    renameConcept: (id: string, name: string) => write("PATCH", `/concepts/${id}`, { name }),
    createSubject: (input: { name: string; gradeLevel: string; framework: string }) =>
      write<DraftSubject>("POST", "/subjects", input),
    reorderTopics: (subjectId: string, parentId: string | null, topicIds: string[]) =>
      write("PUT", `/subjects/${subjectId}/topics/order`, { parentId, topicIds }),
    reorderConcepts: (lessonId: string, conceptIds: string[]) =>
      write("PUT", `/topics/${lessonId}/concepts/order`, { conceptIds }),
    archiveConcept: (id: string) => write("POST", `/concepts/${id}/archive`),
    restoreConcept: (id: string) => write("POST", `/concepts/${id}/restore`),
    deleteTopic: (id: string) => write("DELETE", `/topics/${id}`),
    deleteConcept: (id: string) => write("DELETE", `/concepts/${id}`),
    getChanges: (signal: AbortSignal) => read<DraftChanges>("/platform/draft/changes", signal),
    listReleases: (size: number, signal?: AbortSignal) =>
      requestApi<ReleasePage>(baseUrl, `/api/v1/curriculum/platform/releases?page=0&size=${size}`, {
        headers,
        ...(signal ? { signal } : {}),
      }),
    // No Idempotency-Key: expectedVersion makes a retry fail as stale instead of publishing twice.
    publish: (note: string, expectedVersion: number) =>
      requestApi<Release>(baseUrl, "/api/v1/curriculum/platform/releases", {
        method: "POST",
        headers: { ...headers, "Content-Type": "application/json" },
        body: JSON.stringify({ note, expectedVersion }),
      }),
  };
}

export type DraftApi = ReturnType<typeof draftApi>;
