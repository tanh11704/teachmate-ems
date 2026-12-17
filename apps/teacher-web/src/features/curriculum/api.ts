import type { LoginSession } from "@teachmate/auth";
import { requestApi } from "@teachmate/api-client";

export type SubjectStatus = "ACTIVE" | "ARCHIVED";

export type Subject = {
  id: string;
  workspaceId: string;
  name: string;
  gradeLevel: string;
  framework: string | null;
  status: SubjectStatus;
  createdAt: string;
  updatedAt: string;
};

export type Topic = {
  id: string;
  subjectId: string;
  parentId: string | null;
  kind: "CHAPTER" | "LESSON";
  name: string;
  sortOrder: number;
  createdAt: string;
  updatedAt: string;
};

export type Concept = {
  id: string;
  subjectId: string;
  lessonId: string;
  name: string;
  description: string | null;
  sortOrder: number;
  status: "ACTIVE" | "ARCHIVED";
  createdAt: string;
  updatedAt: string;
};

export type SubjectTree = {
  subject: Subject;
  chapters: {
    id: string;
    name: string;
    sortOrder: number;
    lessons: { id: string; name: string; sortOrder: number; concepts: Concept[] }[];
  }[];
};

/** Published platform curriculum shared by every workspace; teachers can only read it. */
export type PlatformSubject = {
  id: string;
  name: string;
  gradeLevel: string | null;
  framework: string | null;
  version: number;
};

export type PlatformConceptLink = { id: string; name: string };

export type PlatformConcept = {
  id: string;
  name: string;
  description: string | null;
  sortOrder: number;
  prerequisites?: PlatformConceptLink[];
  dependents?: PlatformConceptLink[];
};

export type PlatformTree = {
  version: number;
  subject: PlatformSubject;
  chapters: {
    id: string;
    name: string;
    sortOrder: number;
    lessons: {
      id: string;
      name: string;
      sortOrder: number;
      concepts: PlatformConcept[];
    }[];
  }[];
};

export type SaveSubjectInput = { name: string; gradeLevel: string; framework: string };
export type PrerequisiteSource = "WORKSPACE" | "PLATFORM";
export type ConceptLink = {
  id: string;
  name: string;
  status: Concept["status"];
  lessonId: string;
  lessonName: string;
  subjectId?: string;
  subjectName?: string;
  subjectGradeLevel?: string;
  subjectStatus?: SubjectStatus;
  source?: PrerequisiteSource;
};
export type ConceptPrerequisites = { prerequisites: ConceptLink[]; dependents: ConceptLink[] };
export type SubjectFilter = { q?: string; gradeLevel?: string; status?: SubjectStatus };

export type CurriculumChange = {
  id: string;
  nodeType: "SUBJECT" | "CHAPTER" | "LESSON" | "CONCEPT";
  nodeId: string;
  action:
    | "CREATED"
    | "RENAMED"
    | "DESCRIPTION_CHANGED"
    | "MOVED"
    | "REORDERED"
    | "ARCHIVED"
    | "RESTORED"
    | "DELETED"
    | "SUBJECT_UPDATED"
    | "PREREQUISITE_ADDED"
    | "PREREQUISITE_REMOVED";
  relatedNodeId?: string | null;
  relatedName?: string | null;
  nameBefore?: string | null;
  nameAfter?: string | null;
  parentBefore?: string | null;
  parentAfter?: string | null;
  parentNameBefore?: string | null;
  parentNameAfter?: string | null;
  actorId: string;
  occurredAt: string;
};

export type CurriculumChangePage = {
  items: CurriculumChange[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  hasNext: boolean;
};

/** Binds the session and tenant once so each call only names its own path and body. */
export function curriculumApi(baseUrl: string, session: LoginSession, tenantId: string) {
  function read<T>(path: string, signal?: AbortSignal) {
    return requestApi<T>(baseUrl, `/api/v1/curriculum${path}`, {
      headers: { Authorization: `Bearer ${session.accessToken}`, "X-Tenant-Id": tenantId },
      ...(signal ? { signal } : {}),
    });
  }
  function write<T>(method: "POST" | "PATCH" | "PUT" | "DELETE", path: string, body?: unknown) {
    return requestApi<T>(baseUrl, `/api/v1/curriculum${path}`, {
      method,
      headers: {
        Authorization: `Bearer ${session.accessToken}`,
        "Content-Type": "application/json",
        ...(method === "POST" ? { "Idempotency-Key": crypto.randomUUID() } : {}),
        "X-Tenant-Id": tenantId,
      },
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    });
  }
  return {
    getPrerequisites: (id: string, signal?: AbortSignal) =>
      read<ConceptPrerequisites>(`/concepts/${id}/prerequisites`, signal),
    addPrerequisite: (id: string, prerequisiteId: string, source?: PrerequisiteSource) =>
      write<void>("POST", `/concepts/${id}/prerequisites`, {
        prerequisiteId,
        ...(source ? { source } : {}),
      }),
    removePrerequisite: (id: string, prerequisiteId: string) =>
      write<void>("DELETE", `/concepts/${id}/prerequisites/${prerequisiteId}`),
    listSubjects(filter: SubjectFilter, signal?: AbortSignal) {
      const query = new URLSearchParams();
      for (const [key, value] of Object.entries(filter)) if (value) query.set(key, value);
      const search = query.toString();
      return read<Subject[]>(`/subjects${search ? `?${search}` : ""}`, signal);
    },
    createSubject: (input: SaveSubjectInput) => write<Subject>("POST", "/subjects", input),
    updateSubject: (id: string, input: SaveSubjectInput) =>
      write<Subject>("PATCH", `/subjects/${id}`, input),
    restoreSubject: (id: string) => write<Subject>("POST", `/subjects/${id}/restore`),
    archiveSubject: (id: string) => write<Subject>("POST", `/subjects/${id}/archive`),
    getTree: (subjectId: string, signal?: AbortSignal) =>
      read<SubjectTree>(`/subjects/${subjectId}/tree`, signal),
    listPlatformSubjects: (signal?: AbortSignal) =>
      read<PlatformSubject[]>("/platform/subjects", signal),
    getPlatformTree: (subjectId: string, signal?: AbortSignal) =>
      read<PlatformTree>(`/platform/subjects/${subjectId}/tree`, signal),
    listSubjectChanges: (id: string, page = 0, size = 20, signal?: AbortSignal) =>
      read<CurriculumChangePage>(`/subjects/${id}/changes?page=${page}&size=${size}`, signal),
    listConceptChanges: (id: string, page = 0, size = 20, signal?: AbortSignal) =>
      read<CurriculumChangePage>(`/concepts/${id}/changes?page=${page}&size=${size}`, signal),
    createTopic: (subjectId: string, input: { parentId: string | null; name: string }) =>
      write<Topic>("POST", `/subjects/${subjectId}/topics`, input),
    updateTopic: (id: string, input: { name?: string; parentId?: string }) =>
      write<Topic>("PATCH", `/topics/${id}`, input),
    deleteTopic: (id: string) => write<void>("DELETE", `/topics/${id}`),
    reorderTopics: (subjectId: string, parentId: string | null, topicIds: string[]) =>
      write<Topic[]>("PUT", `/subjects/${subjectId}/topics/order`, { parentId, topicIds }),
    createConcept: (lessonId: string, input: { name: string; description?: string }) =>
      write<Concept>("POST", `/topics/${lessonId}/concepts`, input),
    updateConcept: (
      id: string,
      input: { name?: string; description?: string; lessonId?: string },
    ) => write<Concept>("PATCH", `/concepts/${id}`, input),
    deleteConcept: (id: string) => write<void>("DELETE", `/concepts/${id}`),
    archiveConcept: (id: string) => write<Concept>("POST", `/concepts/${id}/archive`),
    restoreConcept: (id: string) => write<Concept>("POST", `/concepts/${id}/restore`),
    reorderConcepts: (lessonId: string, conceptIds: string[]) =>
      write<Concept[]>("PUT", `/topics/${lessonId}/concepts/order`, { conceptIds }),
  };
}

export type CurriculumApi = ReturnType<typeof curriculumApi>;
