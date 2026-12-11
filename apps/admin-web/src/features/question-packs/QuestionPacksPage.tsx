import { useEffect, useState, type ButtonHTMLAttributes, type ReactNode } from "react";
import { Button as SharedButton } from "@teachmate/ui";
import type { ApiError } from "@teachmate/api-client";
import { RIGHTS_BASES, type RightsBasis, type questionPackApi } from "./api";
import { questionPackAssets } from "./assets";
import { useQuestionPacks } from "./useQuestionPacks";

const card = "border-line bg-paper min-w-0 rounded-2xl border p-4 sm:p-5";
const field =
  "border-line bg-paper focus-visible:ring-brand min-w-0 w-full rounded-lg border px-3 py-2 text-ink focus-visible:ring-2";
function Button({
  className = "",
  primary = false,
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & { primary?: boolean }) {
  const colors = primary
    ? "border-brand bg-brand text-white hover:bg-brand/90"
    : "border-line bg-paper text-ink hover:border-brand/40 hover:bg-brand-soft aria-pressed:border-brand/40 aria-pressed:bg-brand-soft";
  return (
    <SharedButton
      className={`focus-visible:ring-brand min-h-10 min-w-0 cursor-pointer rounded-lg border px-3 py-2 text-sm font-semibold focus-visible:ring-2 focus-visible:ring-offset-2 active:scale-[0.98] disabled:cursor-not-allowed disabled:opacity-50 disabled:active:scale-100 ${colors} ${className}`}
      {...props}
    />
  );
}
const dateFormat = new Intl.DateTimeFormat("vi-VN", {
  dateStyle: "short",
  timeStyle: "short",
  timeZone: "Asia/Ho_Chi_Minh",
});

function ErrorNotice({ error }: { error: ApiError }) {
  return (
    <div role="alert" className="bg-danger-soft text-danger wrap-anywhere rounded-xl p-3 text-sm">
      <p className="font-semibold">
        {error.status === 403 ? "Bạn không có quyền quản lý gói câu hỏi." : error.message}
      </p>
      {error.fieldErrors.length > 0 && (
        <ul className="mt-2 list-inside list-disc">
          {error.fieldErrors.map(({ field, code, message }) => {
            const item = /^\/items\/(\d+)/.exec(field);
            return (
              <li key={`${field}-${code}`}>
                {item ? `Câu ${Number(item[1]) + 1} · ` : ""}
                {message}
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}

function Pager({
  page,
  hasNext,
  label,
  change,
}: {
  page: number;
  hasNext: boolean;
  label: string;
  change: (page: number) => void;
}) {
  if (page === 0 && !hasNext) return null;
  return (
    <nav aria-label={label} className="mt-3 grid grid-cols-2 gap-2">
      <Button type="button" disabled={page === 0} onClick={() => change(page - 1)}>
        Trang trước
      </Button>
      <Button type="button" disabled={!hasNext} onClick={() => change(page + 1)}>
        Trang sau
      </Button>
    </nav>
  );
}

function CoverPreview({
  api,
  file,
  id,
}: {
  api: ReturnType<typeof questionPackApi>;
  file?: File;
  id: string;
}) {
  const [src, setSrc] = useState("");
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    const controller = new AbortController();
    let url: string | undefined;
    const load = file ? Promise.resolve(file) : id ? api.cover(id, controller.signal) : undefined;
    void load?.then(
      (image) => {
        if (controller.signal.aborted) return;
        url = URL.createObjectURL(image);
        setSrc(url);
      },
      () => {
        if (!controller.signal.aborted) setFailed(true);
      },
    );
    return () => {
      controller.abort();
      if (url) URL.revokeObjectURL(url);
    };
  }, [api, file, id]);
  return (
    <div className="from-app to-brand-soft text-muted bg-linear-to-br grid aspect-video w-full place-items-center overflow-hidden rounded-xl">
      {src && !failed ? (
        <img
          className="h-full w-full object-cover"
          width={640}
          height={360}
          alt="Ảnh bìa gói câu hỏi"
          loading="lazy"
          src={src}
          onError={() => setFailed(true)}
        />
      ) : (
        <div className="grid justify-items-center gap-2 p-3 text-center text-xs">
          <img {...questionPackAssets.coverFallback} />
          {failed ? "Không thể xem trước ảnh bìa" : id ? "Đang tải ảnh bìa" : "Ảnh bìa xem trước"}
        </div>
      )}
    </div>
  );
}

function SectionTitle({ icon, children }: { icon: string; children: ReactNode }) {
  return (
    <h2 className="text-ink flex items-center gap-2 text-base font-bold">
      <span
        aria-hidden="true"
        className="bg-brand-soft text-brand grid size-8 shrink-0 place-items-center rounded-lg"
      >
        {icon}
      </span>
      {children}
    </h2>
  );
}

export function QuestionPacksPage({ token, workspaceId }: { token: string; workspaceId: string }) {
  const pack = useQuestionPacks(token, workspaceId);
  const [searchText, setSearchText] = useState("");
  const locked = pack.saving || pack.opening;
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
                        <span className="text-muted mt-1 block text-xs">
                          {draft.subject} · {draft.questionCount} câu
                        </span>
                        <span className="text-muted mt-1 block text-xs">
                          {dateFormat.format(new Date(draft.updatedAt))}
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
          {!pack.opening && (
            <form
              className="min-w-0 space-y-4"
              onSubmit={(event) => {
                event.preventDefault();
                void pack.save();
              }}
            >
              <fieldset disabled={locked} className={`${card} space-y-3`}>
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <SectionTitle icon="▣">
                    {pack.draft ? "Chỉnh sửa bản nháp" : "Thông tin gói"}
                  </SectionTitle>
                  <span className="bg-brand-soft text-brand rounded-full px-3 py-1 text-xs font-semibold">
                    Bản nháp{pack.draft ? ` · Lần lưu ${pack.draft.draftRevision}` : ""}
                  </span>
                </div>
                <div className="grid min-w-0 gap-3 sm:grid-cols-2">
                  <label className="min-w-0 space-y-1 text-sm font-medium">
                    <span>Tiêu đề</span>
                    <input
                      className={field}
                      value={fields.title}
                      required
                      maxLength={200}
                      placeholder="Ôn tập đạo hàm"
                      onChange={(e) => pack.setFields({ ...fields, title: e.target.value })}
                    />
                  </label>
                  <label className="min-w-0 space-y-1 text-sm font-medium">
                    <span>Môn</span>
                    <input
                      className={field}
                      value={fields.subject}
                      required
                      maxLength={120}
                      placeholder="Toán"
                      onChange={(e) => pack.setFields({ ...fields, subject: e.target.value })}
                    />
                  </label>
                </div>
                <label className="block space-y-1 text-sm font-medium">
                  <span>Độ phủ chương trình</span>
                  <textarea
                    className={field}
                    value={fields.coverage}
                    required
                    maxLength={2000}
                    rows={2}
                    placeholder="Khối 12 · Đạo hàm và ứng dụng"
                    onChange={(e) => pack.setFields({ ...fields, coverage: e.target.value })}
                  />
                </label>
                <label className="block space-y-1 text-sm font-medium">
                  <span>Điều khoản sử dụng</span>
                  <textarea
                    className={field}
                    value={fields.terms}
                    required
                    maxLength={10000}
                    rows={3}
                    placeholder="Mô tả phạm vi sử dụng của gói"
                    onChange={(e) => pack.setFields({ ...fields, terms: e.target.value })}
                  />
                </label>
                <div className="grid min-w-0 items-start gap-3 sm:grid-cols-2">
                  <label className="min-w-0 space-y-1 text-sm font-medium">
                    <span>Ảnh bìa (PNG hoặc JPEG)</span>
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
                  </label>
                  <CoverPreview
                    key={
                      pack.coverFile
                        ? `${pack.coverFile.name}-${pack.coverFile.lastModified}`
                        : fields.coverMediaId
                    }
                    api={pack.api}
                    file={pack.coverFile}
                    id={fields.coverMediaId}
                  />
                </div>
              </fieldset>

              <fieldset disabled={locked} className={`${card} space-y-3`}>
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

              <fieldset disabled={locked} className={`${card} space-y-3`}>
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
                      <label className="min-w-0 space-y-1 text-sm font-medium">
                        <span>Căn cứ quyền phân phối</span>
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
                      </label>
                      <label className="min-w-0 space-y-1 text-sm font-medium">
                        <span>Dẫn chứng</span>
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
                      </label>
                    </div>
                  </div>
                ))}
              </fieldset>

              <div className="flex flex-wrap items-center gap-3">
                <Button
                  primary
                  className="w-full sm:w-auto"
                  type="submit"
                  disabled={locked || (!pack.draft && items.length === 0)}
                >
                  {pack.saving ? "Đang lưu bản nháp…" : "Lưu bản nháp"}
                </Button>
                {pack.saving && (
                  <span role="status" className="text-muted text-sm">
                    Đang ghi dữ liệu.
                  </span>
                )}
                {pack.error && (
                  <span className="text-danger text-sm">
                    Lưu chưa hoàn tất. Xem thông báo phía trên.
                  </span>
                )}
                {pack.notice && <span className="text-brand text-sm">{pack.notice}</span>}
              </div>
            </form>
          )}
        </div>
      </div>
    </section>
  );
}
