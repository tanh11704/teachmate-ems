import { bySubject, changeSentence, changeSummary } from "./changeText";
import { primaryButton, secondaryButton } from "./InlineName";
import type { Publishing } from "./usePublishing";

/** Long lists start folded so the summary and the next button stay within reach. */
const OPEN_LIMIT = 20;

export function ReviewStep({
  publishing,
  onBack,
  onNext,
}: {
  publishing: Publishing;
  onBack: () => void;
  onNext: () => void;
}) {
  const { changes } = publishing;
  if (publishing.loadingChanges)
    return (
      <p className="mt-8" role="status">
        Đang so sánh bản nháp với phiên bản giáo viên đang thấy…
      </p>
    );
  if (publishing.changesError)
    return (
      <div className="bg-danger-soft text-danger mt-8 rounded-md p-4" role="alert">
        <p>{publishing.changesError}</p>
        <button className={`${secondaryButton} mt-3`} onClick={publishing.reload} type="button">
          Thử lại
        </button>
      </div>
    );
  if (!changes) return null;
  if (!changes.items.length)
    return (
      <div className="border-line bg-paper mt-8 rounded-xl border border-dashed p-8 text-center">
        <p className="text-lg font-semibold">Chưa có gì mới để phát hành.</p>
        <p className="text-muted mt-2">
          {changes.baseVersion
            ? `Bản nháp đang giống hệt phiên bản ${changes.baseVersion} mà giáo viên đang thấy.`
            : "Bản nháp chưa có nội dung nào."}
        </p>
        <button className={`${primaryButton} mt-5`} onClick={onBack} type="button">
          Quay lại soạn nội dung
        </button>
      </div>
    );
  return (
    <section aria-labelledby="review-title" className="mt-8">
      <h2 className="text-2xl font-bold" id="review-title">
        Kiểm tra thay đổi
      </h2>
      <p className="text-muted mt-1">
        {changes.baseVersion
          ? `So với phiên bản ${changes.baseVersion} mà giáo viên đang thấy:`
          : "Đây là lần phát hành đầu tiên. Giáo viên sẽ thấy toàn bộ nội dung sau:"}
      </p>
      <p className="bg-brand-soft mt-4 rounded-xl p-4 text-lg font-semibold">
        {changeSummary(changes.items)}
      </p>
      {bySubject(changes.items).map((group) => (
        <details
          className="border-line bg-paper mt-4 rounded-xl border px-4"
          key={group.id}
          open={group.items.length <= OPEN_LIMIT}
        >
          <summary className="flex min-h-11 cursor-pointer items-center font-bold">
            {group.name} – {group.items.length} thay đổi
          </summary>
          <ul className="grid list-disc gap-2 pb-4 pl-6">
            {group.items.map((item) => (
              <li key={`${item.nodeId}:${item.change}`}>{changeSentence(item)}</li>
            ))}
          </ul>
        </details>
      ))}
      <div className="mt-6 flex flex-wrap gap-3">
        <button className={secondaryButton} onClick={onBack} type="button">
          Quay lại soạn nội dung
        </button>
        <button className={primaryButton} onClick={onNext} type="button">
          Tiếp: Phát hành
        </button>
      </div>
    </section>
  );
}
