import { useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { Button } from "@teachmate/ui";
import { Link, useParams, useSearchParams } from "react-router-dom";
import type { Pack, PackDetail, Sample } from "./api";
import { useCatalog } from "./useCatalog";

const root = "/question-packs";
const card = "border-line bg-paper min-w-0 rounded-2xl border p-4 sm:p-6";
const control =
  "border-line bg-paper focus-visible:ring-brand w-full min-w-0 rounded-lg border px-3 py-2 min-h-11 focus-visible:ring-2";
const action =
  "border-line focus-visible:ring-brand enabled:hover:bg-brand-soft min-h-11 rounded-lg border px-4 py-2 font-semibold focus-visible:ring-2";
const link =
  "text-brand hover:bg-brand-soft active:opacity-75 focus-visible:ring-brand inline-flex min-h-11 cursor-pointer items-center gap-2 rounded-lg px-3 py-2 font-semibold focus-visible:ring-2";
const priceFormat = new Intl.NumberFormat("vi-VN", { style: "currency", currency: "VND" });
const dateFormat = new Intl.DateTimeFormat("vi-VN", {
  dateStyle: "medium",
  timeZone: "Asia/Ho_Chi_Minh",
});
const grades = Array.from({ length: 12 }, (_, index) => index + 1);
const questionTypes: Record<Sample["type"], string> = {
  MULTIPLE_CHOICE: "Trắc nghiệm",
  TRUE_FALSE: "Đúng / Sai",
  SHORT_ANSWER: "Trả lời ngắn",
  ESSAY: "Tự luận",
};

function PackIcon() {
  return (
    <svg
      aria-hidden="true"
      className="size-5 shrink-0"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.7"
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      <path d="M4 7.5 12 3l8 4.5v9L12 21l-8-4.5v-9Zm0 0 8 4.5 8-4.5M12 12v9M8 5.25l8 4.5" />
    </svg>
  );
}

export function QuestionPackCatalogPage() {
  const session = useAuthSession()?.session;
  const workspace = useActiveWorkspace()?.activeWorkspace;
  if (!session || !workspace?.roles.includes("TEACHER"))
    return (
      <p role="alert">Bạn cần vai trò giáo viên trong không gian làm việc này để xem catalog.</p>
    );
  return (
    <CatalogContent
      key={`${session.user.id}:${workspace.workspaceId}`}
      token={session.accessToken}
      workspace={workspace.workspaceId}
    />
  );
}

export function CatalogContent({ token, workspace }: { token: string; workspace: string }) {
  const { packId } = useParams();
  const [search, setSearch] = useSearchParams();
  const query = search.toString();
  const pathname = query ? `${root}?${query}` : root;
  const { result, reload } = useCatalog(token, workspace, packId, query);
  const page = Number(search.get("page") ?? "0");
  const goTo = (next: number) => {
    const params = new URLSearchParams(search);
    params.set("page", String(next));
    setSearch(params);
  };

  return (
    <section
      className="mx-auto min-w-0 max-w-6xl space-y-5"
      aria-labelledby={!packId || result?.kind === "detail" ? "catalog-title" : undefined}
    >
      {packId ? (
        <Link className={link} to={pathname}>
          ← Về catalog
        </Link>
      ) : (
        <header className={`${card} flex flex-wrap items-center gap-4`}>
          <span className="bg-brand-soft text-brand rounded-xl p-3">
            <PackIcon />
          </span>
          <div className="min-w-0">
            <h1 id="catalog-title" className="font-display text-2xl font-bold sm:text-3xl">
              Kho gói câu hỏi
            </h1>
            <p className="text-muted mt-1">Tìm gói theo môn, khối lớp, độ phủ và ngân sách.</p>
          </div>
        </header>
      )}
      {!packId && (
        <form
          key={query}
          className={`${card} grid items-end gap-3 sm:grid-cols-2 xl:grid-cols-5`}
          onSubmit={(event) => {
            event.preventDefault();
            const filters = new URLSearchParams();
            for (const [name, value] of new FormData(event.currentTarget)) {
              if (typeof value === "string" && value.trim()) filters.set(name, value.trim());
            }
            if (filters.toString() === query) reload();
            else setSearch(filters);
          }}
        >
          <label className="min-w-0 space-y-1 text-sm font-semibold">
            <span>Môn học</span>
            <input
              className={control}
              name="subject"
              defaultValue={search.get("subject") ?? ""}
              maxLength={120}
              placeholder="Ví dụ: Toán"
            />
          </label>
          <label className="min-w-0 space-y-1 text-sm font-semibold">
            <span>Khối lớp</span>
            <select
              name="grade"
              className={`${control} cursor-pointer`}
              defaultValue={search.get("grade") ?? ""}
            >
              <option value="">Tất cả các khối</option>
              <option value="UNCLASSIFIED">Chưa phân loại</option>
              {grades.map((grade) => (
                <option key={grade} value={grade}>
                  Lớp {grade}
                </option>
              ))}
            </select>
          </label>
          <label className="min-w-0 space-y-1 text-sm font-semibold">
            <span>Độ phủ chương trình</span>
            <input
              className={control}
              name="coverage"
              defaultValue={search.get("coverage") ?? ""}
              maxLength={2000}
              placeholder="Ví dụ: Đạo hàm"
            />
          </label>
          <PriceFilter label="Giá từ (đ)" name="minPrice" value={search.get("minPrice") ?? ""} />
          <PriceFilter label="Giá đến (đ)" name="maxPrice" value={search.get("maxPrice") ?? ""} />
          <div className="flex flex-wrap items-center gap-2 sm:col-span-2 xl:col-span-5">
            <Button type="submit" className={`${action} w-full sm:w-auto`} disabled={!result}>
              {result ? "Áp dụng bộ lọc" : "Đang tải…"}
            </Button>
            {query && (
              <Link className={link} to={root}>
                Xóa bộ lọc
              </Link>
            )}
          </div>
        </form>
      )}
      {!result ? (
        <p className={card} role="status">
          Đang tải {packId ? "chi tiết gói câu hỏi" : "catalog"}…
        </p>
      ) : result.kind === "error" ? (
        <div className={`${card} space-y-3`}>
          <p role="alert">{result.message}</p>
          {![401, 403, 404].includes(result.status ?? 0) && (
            <Button className={action} onClick={reload}>
              Thử lại
            </Button>
          )}
        </div>
      ) : result.kind === "detail" ? (
        <DetailView detail={result.value} />
      ) : (
        <>
          {result.value.items.length ? (
            <ul className="grid min-w-0 gap-4 lg:grid-cols-2">
              {result.value.items.map((pack) => (
                <li key={pack.packId} className={`${card} flex flex-col gap-3`}>
                  <PackHeading pack={pack} />
                  <p className="text-muted wrap-anywhere">{pack.coverage}</p>
                  <div className="mt-auto flex flex-wrap items-center justify-between gap-2">
                    <Price pack={pack} />
                    <Link
                      className={link}
                      aria-label={`Xem chi tiết ${pack.title}`}
                      to={`${root}/${pack.packId}${query ? `?${query}` : ""}`}
                    >
                      Xem chi tiết <span aria-hidden="true">→</span>
                    </Link>
                  </div>
                </li>
              ))}
            </ul>
          ) : (
            <div className={`${card} flex items-center gap-3`} role="status">
              <PackIcon /> Không tìm thấy gói câu hỏi phù hợp.
            </div>
          )}
          {(page > 0 || result.value.hasNext) && (
            <nav aria-label="Trang catalog" className="flex flex-wrap items-center gap-3">
              <Button className={action} disabled={page <= 0} onClick={() => goTo(page - 1)}>
                Trang trước
              </Button>
              <span>Trang {page + 1}</span>
              <Button
                className={action}
                disabled={!result.value.hasNext}
                onClick={() => goTo(page + 1)}
              >
                Trang sau
              </Button>
            </nav>
          )}
        </>
      )}
    </section>
  );
}

function PriceFilter({ label, name, value }: { label: string; name: string; value: string }) {
  return (
    <label className="min-w-0 space-y-1 text-sm font-semibold">
      <span>{label}</span>
      <input
        className={control}
        inputMode="numeric"
        pattern="[0-9]*"
        maxLength={19}
        name={name}
        defaultValue={value}
        placeholder="Không giới hạn"
      />
    </label>
  );
}

function PackHeading({ pack, detail = false }: { pack: Pack; detail?: boolean }) {
  const Heading = detail ? "h1" : "h2";
  return (
    <div className="flex min-w-0 items-start gap-3">
      <span className="bg-brand-soft text-brand rounded-lg p-2">
        <PackIcon />
      </span>
      <div className="min-w-0 space-y-1">
        <Heading
          id={detail ? "catalog-title" : undefined}
          className={`wrap-anywhere font-display font-bold ${detail ? "text-2xl sm:text-3xl" : "text-lg"}`}
        >
          {pack.title}
        </Heading>
        <p className="text-muted wrap-anywhere text-sm">
          {pack.subject} · {pack.gradeLevel == null ? "Chưa phân loại" : `Lớp ${pack.gradeLevel}`} ·{" "}
          {pack.questionCount} câu
        </p>
      </div>
    </div>
  );
}

function Price({ pack }: { pack: Pack }) {
  return (
    <p className="text-brand wrap-anywhere text-xl font-bold tabular-nums">
      {priceFormat.format(BigInt(pack.amount))}
    </p>
  );
}

function DetailView({ detail }: { detail: PackDetail }) {
  const { pack } = detail;
  return (
    <>
      <header className={`${card} space-y-4`}>
        <div className="flex flex-wrap justify-between gap-4">
          <PackHeading pack={pack} detail />
          <Price pack={pack} />
        </div>
        <p className="text-muted text-sm">
          Phiên bản {pack.packVersion} · Phát hành{" "}
          <time dateTime={pack.publishedAt}>{dateFormat.format(new Date(pack.publishedAt))}</time>
        </p>
        <div>
          <h2 className="font-semibold">Độ phủ chương trình</h2>
          <p className="wrap-anywhere whitespace-pre-wrap">{pack.coverage}</p>
        </div>
        <div>
          <h2 className="font-semibold">Điều khoản sử dụng</h2>
          <p className="wrap-anywhere whitespace-pre-wrap">{detail.licenseTerms}</p>
        </div>
      </header>
      <section className={`${card} space-y-4`} aria-labelledby="sample-heading">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 id="sample-heading" className="font-display text-xl font-bold">
            Câu hỏi mẫu
          </h2>
          {detail.previewAvailable && (
            <span className="bg-brand-soft text-brand rounded-full px-3 py-1 text-sm font-semibold">
              {detail.samples.length} / {pack.questionCount} câu · Đã ẩn đáp án
            </span>
          )}
        </div>
        {detail.previewAvailable ? (
          <ol className="space-y-3">
            {detail.samples.map((sample) => (
              <li
                key={sample.number}
                className="border-line bg-app min-w-0 space-y-2 rounded-xl border p-3"
              >
                <p className="text-brand text-sm font-semibold">
                  Câu {sample.number} · {questionTypes[sample.type]}
                </p>
                <p className="wrap-anywhere whitespace-pre-wrap">{sample.stem}</p>
                {sample.choices.length > 0 && (
                  <ul className="wrap-anywhere list-disc space-y-1 ps-5">
                    {sample.choices.map((choice, index) => (
                      <li key={index}>{choice || "Nội dung đã ẩn"}</li>
                    ))}
                  </ul>
                )}
                {sample.hasMedia && (
                  <p className="text-muted text-sm">Đã ẩn tệp đính kèm trong bản xem trước.</p>
                )}
              </li>
            ))}
          </ol>
        ) : (
          <p className="text-muted">Gói quá nhỏ để xem trước.</p>
        )}
      </section>
    </>
  );
}
