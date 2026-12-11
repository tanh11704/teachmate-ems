import { useState } from "react";
import { RIGHTS_BASES, type RightsBasis } from "./api";
import {
  Button,
  CoverPreview,
  DraftField,
  ErrorNotice,
  Pager,
  SectionTitle,
  card,
  PackTime,
  field,
} from "./components";
import { useQuestionPacks } from "./useQuestionPacks";

export function QuestionPacksPage({ token, workspaceId }: { token: string; workspaceId: string }) {
  const pack = useQuestionPacks(token, workspaceId);
  const [searchText, setSearchText] = useState("");
  const locked = pack.saving || pack.opening || pack.submitting;
  const readOnly = locked || pack.inReview;
  const { fields, items } = pack;

  return (
    <section className="min-w-0 space-y-5">
      <header className={card}>
        <p className="text-brand text-sm font-semibold">Marketplace · Nội dung nền tảng</p>
        <h1 className="font-display mt-1 text-2xl font-bold sm:text-3xl">Gói câu hỏi</h1>
        <p className="text-muted mt-2 text-sm">
          Chọn phiên bản câu đã duyệt và khai báo quyền phân phối cho từng câu.
        </p>
      </header>

      <div className="grid min-w-0 items-start gap-4 xl:grid-cols-[minmax(0,1fr)_minmax(0,2.4fr)]">
        <aside className={card}>
          <SectionTitle icon="▤">Bản nháp của nền tảng</SectionTitle>
          <Button type="button" className="mt-3 w-full" disabled={locked} onClick={pack.newDraft}>
            + Tạo bản nháp
          </Button>
          {pack.drafts.loading && (
            <p role="status" className="text-muted mt-3 text-sm">
              Đang tải bản nháp…
            </p>
          )}
          {pack.drafts.error && (
            <div className="mt-3 space-y-2">
              <ErrorNotice error={pack.drafts.error} />
              <Button type="button" onClick={pack.reload}>
                Tải lại
              </Button>
            </div>
          )}
          {pack.drafts.data && (
            <>
              {pack.drafts.data.items.length === 0 && (
                <p className="text-muted mt-3 rounded-xl border border-dashed p-3 text-sm">
                  Chưa có bản nháp trong trang này.
                </p>
              )}
              <ul className="mt-3 space-y-2">
                {pack.drafts.data.items.map((draft) => (
                  <li key={draft.id}>
                    <Button
                      type="button"
                      className="wrap-anywhere w-full whitespace-normal text-left"
                      aria-pressed={draft.id === pack.draft?.id}
                      disabled={locked}
                      onClick={() => void pack.openDraft(draft.id)}
                    >
                      <span className="block">
                        <span className="block font-semibold">{draft.title}</span>
                        {draft.status === "REVIEW" && (
                          <span className="bg-attention/25 text-ink mt-1 inline-block rounded-full px-2 py-1 text-xs font-semibold">
                            Chờ duyệt
                          </span>
                        )}
                        <span className="text-muted mt-1 block text-xs">
                          {draft.subject} · {draft.questionCount} câu
                        </span>
                        <span className="text-muted mt-1 block text-xs">
                          <PackTime at={draft.updatedAt} />
                        </span>
                      </span>
                    </Button>
                  </li>
                ))}
              </ul>
              <Pager
                page={pack.draftPage}
                hasNext={pack.drafts.data.hasNext}
                label="Trang bản nháp"
                change={pack.setDraftPage}
              />
            </>
          )}
        </aside>

        <div className="min-w-0 space-y-4">
          {pack.opening && (
            <p role="status" className={card}>
              Đang mở bản nháp…
            </p>
          )}
          {pack.error && <ErrorNotice error={pack.error} />}
          {pack.notice && (
            <p
              role="status"
              className="bg-brand-soft text-brand rounded-xl p-3 text-sm font-semibold"
            >
              {pack.notice}
            </p>
          )}
          {pack.inReview && !pack.opening && (
            <p
              role="status"
              className="border-attention/65 bg-attention/15 rounded-xl border p-3 text-sm"
            >
              Gói đang chờ duyệt. Reviewer sẽ phát hành hoặc trả lại để bạn chỉnh sửa.
            </p>
          )}
          {!pack.opening && (
            <form
              className="min-w-0 space-y-4"
              onSubmit={(event) => {
                event.preventDefault();
                void pack.save();
              }}
            >
              <fieldset disabled={readOnly} className={`${card} space-y-3`}>
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <SectionTitle icon="▣">
                    {pack.draft && !pack.inReview ? "Chỉnh sửa bản nháp" : "Thông tin gói"}
                  </SectionTitle>
                  <span
                    className={`rounded-full px-3 py-1 text-xs font-semibold ${pack.inReview ? "bg-attention/25 text-ink" : "bg-brand-soft text-brand"}`}
                  >
                    {pack.inReview ? "Chờ duyệt" : "Bản nháp"}
                    {pack.draft ? ` · Lần lưu ${pack.draft.draftRevision}` : ""}
                  </span>
                </div>
                <div className="grid min-w-0 gap-3 sm:grid-cols-2">
                  <DraftField
                    label="Tiêu đề"
                    readOnlyText={pack.inReview ? fields.title : undefined}
                  >
                    <input
                      className={field}
                      value={fields.title}
                      required
                      maxLength={200}
                      placeholder="Ôn tập đạo hàm"
                      onChange={(e) => pack.setFields({ ...fields, title: e.target.value })}
                    />
                  </DraftField>
                  <DraftField label="Môn" readOnlyText={pack.inReview ? fields.subject : undefined}>
                    <input
                      className={field}
                      value={fields.subject}
                      required
                      maxLength={120}
                      placeholder="Toán"
                      onChange={(e) => pack.setFields({ ...fields, subject: e.target.value })}
                    />
                  </DraftField>
                </div>
                <DraftField
                  label="Độ phủ chương trình"
                  readOnlyText={pack.inReview ? fields.coverage : undefined}
                >
                  <textarea
                    className={field}
                    value={fields.coverage}
                    required
                    maxLength={2000}
                    rows={2}
                    placeholder="Khối 12 · Đạo hàm và ứng dụng"
                    onChange={(e) => pack.setFields({ ...fields, coverage: e.target.value })}
                  />
                </DraftField>
                <DraftField
                  label="Điều khoản sử dụng"
                  readOnlyText={pack.inReview ? fields.terms : undefined}
                >
                  <textarea
                    className={field}
                    value={fields.terms}
                    required
                    maxLength={10000}
                    rows={3}
                    placeholder="Mô tả phạm vi sử dụng của gói"
                    onChange={(e) => pack.setFields({ ...fields, terms: e.target.value })}
                  />
                </DraftField>
                <div className="grid min-w-0 items-start gap-3 sm:grid-cols-2">
                  <DraftField
                    label="Ảnh bìa (PNG hoặc JPEG)"
                    readOnlyText={pack.inReview ? "Đã có ảnh bìa" : undefined}
                  >
                    <span className="border-line bg-paper hover:border-brand/40 focus-within:ring-brand relative grid min-h-10 min-w-0 grid-cols-[auto_minmax(0,1fr)] items-center gap-2 rounded-lg border px-3 py-2 focus-within:ring-2">
                      <input
                        key={pack.formReset}
                        className="absolute inset-0 size-full cursor-pointer opacity-0 disabled:cursor-not-allowed"
                        aria-label="Chọn ảnh bìa"
                        type="file"
                        accept="image/png,image/jpeg"
                        required={!fields.coverMediaId}
                        onChange={(e) => pack.setCoverFile(e.target.files?.[0])}
                      />
                      <span className="text-brand font-semibold">Chọn tệp</span>
                      <span className="text-muted min-w-0 truncate">
                        {pack.coverFile?.name ??
                          (fields.coverMediaId ? "Đã có ảnh bìa" : "Chưa chọn ảnh")}
                      </span>
                    </span>
                  </DraftField>
                  <CoverPreview
                    key={
                      pack.coverFile
                        ? `${pack.coverFile.name}-${pack.coverFile.lastModified}`
                        : fields.coverMediaId
                    }
                    loadCover={pack.api.cover}
                    file={pack.coverFile}
                    id={fields.coverMediaId}
                  />
                </div>
              </fieldset>

              <fieldset disabled={readOnly} className={`${card} space-y-3`}>
                <SectionTitle icon="⌕">Câu hỏi nền tảng đã duyệt</SectionTitle>
                <div className="grid min-w-0 items-end gap-2 sm:grid-cols-[minmax(0,1fr)_auto]">
                  <label className="min-w-0 space-y-1 text-sm font-medium">
                    <span>Tìm câu hỏi</span>
                    <input
                      className={field}
                      value={searchText}
                      maxLength={200}
                      placeholder="Nội dung hoặc môn học"
                      onChange={(e) => setSearchText(e.target.value)}
                      onKeyDown={(e) => {
                        if (e.key === "Enter") {
                          e.preventDefault();
                          pack.search(searchText);
                        }
                      }}
                    />
                  </label>
                  <Button type="button" className="w-full" onClick={() => pack.search(searchText)}>
                    Tìm kiếm
                  </Button>
                </div>
                {pack.candidates.loading && (
                  <p role="status" className="text-muted text-sm">
                    Đang tải câu hỏi…
                  </p>
                )}
                {pack.candidates.error && (
                  <>
                    <ErrorNotice error={pack.candidates.error} />
                    <Button type="button" onClick={pack.reload}>
                      Tải lại câu hỏi
                    </Button>
                  </>
                )}
                {pack.candidates.data && (
                  <>
                    {pack.candidates.data.items.length === 0 && (
                      <p className="text-muted rounded-xl border border-dashed p-3 text-sm">
                        Không tìm thấy câu hỏi đủ điều kiện.
                      </p>
                    )}
                    <ul className="space-y-2">
                      {pack.candidates.data.items.map((candidate) => {
                        const chosen = items.some(
                          (item) => item.questionId === candidate.questionId,
                        );
                        return (
                          <li
                            key={candidate.questionId}
                            className="border-line grid min-w-0 items-center gap-2 rounded-lg border p-3 sm:grid-cols-[minmax(0,1fr)_auto]"
                          >
                            <div className="wrap-anywhere min-w-0">
                              <p className="text-sm font-medium">{candidate.excerpt}</p>
                              <p className="text-muted mt-1 text-xs">
                                {candidate.subject} · Phiên bản {candidate.version}
                              </p>
                            </div>
                            <Button
                              type="button"
                              className="w-full"
                              disabled={chosen}
                              onClick={() =>
                                pack.setItems([
                                  ...items,
                                  { ...candidate, rightsBasis: "", evidenceReference: "" },
                                ])
                              }
                            >
                              {chosen ? "Đã chọn" : "Thêm"}
                            </Button>
                          </li>
                        );
                      })}
                    </ul>
                    <Pager
                      page={pack.candidatePage}
                      hasNext={pack.candidates.data.hasNext}
                      label="Trang câu hỏi"
                      change={pack.setCandidatePage}
                    />
                  </>
                )}
              </fieldset>

              <fieldset disabled={readOnly} className={`${card} space-y-3`}>
                <SectionTitle icon="✓">Khai báo quyền phân phối ({items.length})</SectionTitle>
                {items.length === 0 && (
                  <p className="text-muted rounded-xl border border-dashed p-3 text-sm">
                    Chọn câu hỏi để nhập căn cứ và dẫn chứng.
                  </p>
                )}
                {items.map((item, index) => (
                  <div
                    key={item.questionId}
                    className="border-line min-w-0 space-y-3 rounded-xl border p-3"
                  >
                    <div className="grid min-w-0 items-start gap-2 sm:grid-cols-[minmax(0,1fr)_auto]">
                      <div className="wrap-anywhere min-w-0">
                        <p className="text-sm font-semibold">{item.excerpt}</p>
                        <p className="text-muted mt-1 text-xs">
                          Phiên bản {item.version}
                          {item.source ? ` · ${item.source}` : ""}
                        </p>
                        <span className="text-muted bg-app mt-1 inline-block rounded-full px-2 py-1 text-xs font-medium">
                          Chưa xác minh
                        </span>
                      </div>
                      <Button
                        type="button"
                        className="w-full"
                        aria-label={`Bỏ câu ${index + 1} khỏi gói`}
                        onClick={() =>
                          pack.setItems(
                            items.filter((candidate) => candidate.questionId !== item.questionId),
                          )
                        }
                      >
                        Bỏ chọn
                      </Button>
                    </div>
                    <div className="grid min-w-0 gap-3 sm:grid-cols-2">
                      <DraftField
                        label="Căn cứ quyền phân phối"
                        readOnlyText={
                          pack.inReview && item.rightsBasis
                            ? RIGHTS_BASES[item.rightsBasis]
                            : undefined
                        }
                      >
                        <select
                          className={`${field} cursor-pointer`}
                          required
                          value={item.rightsBasis}
                          onChange={(e) =>
                            pack.setItems(
                              items.map((current) =>
                                current === item
                                  ? { ...item, rightsBasis: e.target.value as RightsBasis }
                                  : current,
                              ),
                            )
                          }
                        >
                          <option value="">Chọn căn cứ</option>
                          {Object.entries(RIGHTS_BASES).map(([value, label]) => (
                            <option key={value} value={value}>
                              {label}
                            </option>
                          ))}
                        </select>
                      </DraftField>
                      <DraftField
                        label="Dẫn chứng"
                        readOnlyText={pack.inReview ? item.evidenceReference : undefined}
                      >
                        <input
                          className={field}
                          required
                          maxLength={1000}
                          value={item.evidenceReference}
                          placeholder="Số hợp đồng, URL hoặc mã thỏa thuận"
                          onChange={(e) =>
                            pack.setItems(
                              items.map((current) =>
                                current === item
                                  ? { ...item, evidenceReference: e.target.value }
                                  : current,
                              ),
                            )
                          }
                        />
                      </DraftField>
                    </div>
                  </div>
                ))}
              </fieldset>

              <div className="flex flex-wrap items-center gap-3">
                <Button
                  primary
                  className="w-full sm:w-auto"
                  type="submit"
                  disabled={readOnly || (!pack.draft && items.length === 0)}
                >
                  {pack.saving ? "Đang lưu bản nháp…" : "Lưu bản nháp"}
                </Button>
                <Button
                  className="w-full sm:w-auto"
                  type="button"
                  disabled={readOnly || !pack.draft || pack.dirty || items.length === 0}
                  onClick={() => void pack.submit()}
                >
                  {pack.submitting ? "Đang gửi…" : "Gửi duyệt"}
                </Button>
                {pack.draft && pack.dirty && !readOnly && (
                  <span className="text-muted text-sm">Lưu thay đổi trước khi gửi duyệt.</span>
                )}
                {pack.saving && (
                  <span role="status" className="text-muted text-sm">
                    Đang ghi dữ liệu.
                  </span>
                )}
              </div>
            </form>
          )}
        </div>
      </div>
    </section>
  );
}
