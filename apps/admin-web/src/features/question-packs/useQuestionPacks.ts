import { useEffect, useMemo, useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import {
  questionPackApi,
  type Candidate,
  type DraftSummary,
  type PackDraft,
  type PackDraftInput,
  type PackItemInput,
  type Page,
} from "./api";
import { asError, useResource } from "./useResource";

type Selected = PackItemInput & { excerpt: string; source?: string };
type Fields = Omit<PackDraftInput, "items">;
const EMPTY_FIELDS: Fields = { title: "", subject: "", coverage: "", coverMediaId: "", terms: "" };
export function useQuestionPacks(token: string, workspaceId: string) {
  const api = useMemo(() => questionPackApi(token, workspaceId), [token, workspaceId]);
  const [draftPage, setDraftPage] = useState(0);
  const [candidatePage, setCandidatePage] = useState(0);
  const [query, setQuery] = useState("");
  const [refresh, setRefresh] = useState(0);
  const [draft, setDraft] = useState<PackDraft>();
  const [formReset, setFormReset] = useState(0);
  const [fields, setFields] = useState(EMPTY_FIELDS);
  const [items, setItems] = useState<Selected[]>([]);
  const [coverFile, setCoverFile] = useState<File>();
  const [saving, setSaving] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [opening, setOpening] = useState(false);
  const [error, setError] = useState<ApiError>();
  const [notice, setNotice] = useState("");
  const openingRequest = useRef<AbortController | undefined>(undefined);
  const previousUpload = useRef<{ file: File; key: string; id?: string } | undefined>(undefined);
  const createRequest = useRef<{ body: string; key: string } | undefined>(undefined);
  const draftsLoad = useMemo(
    () => (signal: AbortSignal) => api.drafts(draftPage, signal),
    [api, draftPage],
  );
  const candidateLoad = useMemo(
    () => (signal: AbortSignal) => api.candidates(query, candidatePage, signal),
    [api, candidatePage, query],
  );
  const drafts = useResource<Page<DraftSummary>>(draftsLoad, `${draftPage}/${refresh}`);
  const candidates = useResource<Page<Candidate>>(
    candidateLoad,
    `${query}/${candidatePage}/${refresh}`,
  );
  const inReview = draft?.status === "REVIEW";
  const dirty = useMemo(() => {
    if (!draft) return false;
    return (
      Boolean(coverFile) ||
      (Object.keys(fields) as (keyof Fields)[]).some((field) => fields[field] !== draft[field]) ||
      items.length !== draft.items.length ||
      items.some((item, index) => {
        const saved = draft.items[index];
        return (
          item.questionId !== saved.questionId ||
          item.version !== saved.version ||
          item.rightsBasis !== saved.declaration.rightsBasis ||
          item.evidenceReference !== saved.declaration.evidenceReference
        );
      })
    );
  }, [coverFile, draft, fields, items]);

  useEffect(() => () => openingRequest.current?.abort(), []);

  function loadForm(saved?: PackDraft) {
    setDraft(saved);
    setFormReset((value) => value + 1);
    setFields(
      saved
        ? {
            title: saved.title,
            subject: saved.subject,
            coverage: saved.coverage,
            coverMediaId: saved.coverMediaId,
            terms: saved.terms,
          }
        : EMPTY_FIELDS,
    );
    setItems(
      saved?.items.map(({ questionId, version, excerpt, provenance, declaration }) => ({
        questionId,
        version,
        excerpt,
        source: provenance.sourceDocument || provenance.source || undefined,
        rightsBasis: declaration.rightsBasis,
        evidenceReference: declaration.evidenceReference,
      })) ?? [],
    );
    setCoverFile(undefined);
    previousUpload.current = undefined;
    createRequest.current = undefined;
  }

  function newDraft() {
    openingRequest.current?.abort();
    setOpening(false);
    loadForm();
    setError(undefined);
    setNotice("");
  }

  async function openDraft(id: string) {
    openingRequest.current?.abort();
    const controller = new AbortController();
    openingRequest.current = controller;
    setOpening(true);
    setError(undefined);
    setNotice("");
    try {
      const saved = await api.draft(id, controller.signal);
      if (!controller.signal.aborted) loadForm(saved);
    } catch (err) {
      if (!controller.signal.aborted) setError(asError(err));
    } finally {
      if (!controller.signal.aborted) setOpening(false);
    }
  }

  async function save() {
    if (inReview || opening || saving || submitting) return;
    setNotice("");
    setError(undefined);
    if ((!draft && items.length === 0) || (!coverFile && !fields.coverMediaId)) {
      setError(new ApiError(422, { detail: "Chọn ảnh bìa và thêm ít nhất một câu hỏi." }));
      return;
    }
    setSaving(true);
    try {
      let coverMediaId = fields.coverMediaId;
      if (coverFile) {
        const upload =
          previousUpload.current?.file === coverFile
            ? previousUpload.current
            : { file: coverFile, key: crypto.randomUUID() };
        previousUpload.current = upload;
        upload.id ??= (await api.upload(coverFile, upload.key)).id;
        coverMediaId = upload.id;
      }
      const payload: PackDraftInput = {
        ...fields,
        coverMediaId,
        items: items.map(({ questionId, version, rightsBasis, evidenceReference }) => ({
          questionId,
          version,
          rightsBasis,
          evidenceReference,
        })),
      };
      const body = JSON.stringify(payload);
      const request =
        createRequest.current?.body === body
          ? createRequest.current
          : { body, key: crypto.randomUUID() };
      createRequest.current = request;
      const saved = draft
        ? await api.update(draft.id, draft.draftRevision, payload)
        : await api.create(payload, request.key);
      loadForm(saved);
      setDraftPage(0);
      setRefresh((value) => value + 1);
      setNotice("Đã lưu bản nháp.");
    } catch (err) {
      setError(asError(err));
    } finally {
      setSaving(false);
    }
  }

  async function submit() {
    if (!draft || dirty || inReview || !items.length || opening || saving || submitting) return;
    setSubmitting(true);
    setNotice("");
    setError(undefined);
    try {
      const saved = await api.submitForReview(draft.id, draft.draftRevision);
      loadForm(saved);
      setDraftPage(0);
      setRefresh((value) => value + 1);
      setNotice("Đã gửi gói để duyệt.");
    } catch (err) {
      setError(asError(err));
    } finally {
      setSubmitting(false);
    }
  }

  return {
    api,
    drafts,
    candidates,
    draftPage,
    candidatePage,
    setDraftPage,
    setCandidatePage,
    search: (value: string) => {
      setQuery(value);
      setCandidatePage(0);
    },
    reload: () => setRefresh((value) => value + 1),
    draft,
    formReset,
    fields,
    setFields,
    items,
    setItems,
    coverFile,
    setCoverFile,
    saving,
    submitting,
    inReview,
    dirty,
    opening,
    error,
    notice,
    newDraft,
    openDraft,
    save,
    submit,
  };
}
