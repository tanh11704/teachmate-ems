import { Button } from "@teachmate/ui";
import type { LoginSession } from "@teachmate/auth";
import { useState, type ReactNode } from "react";
import { Link, useParams } from "react-router-dom";
import { QuestionContent } from "../questions/QuestionContent";
import { cognitiveLevelLabels } from "./blueprint";
import { type ItemAnalysisItem, confidenceLabels, flagLabels } from "./itemAnalysis";
import { useItemAnalysis } from "./useItemAnalysis";
import { IconAlert, IconGrid, IconInfo } from "./ui/icons";

const panel = "border-line bg-paper min-w-0 rounded-xl border p-4 sm:p-5";
const link =
  "text-brand hover:bg-brand-soft active:bg-brand/15 focus-visible:outline-brand inline-flex min-h-10 w-fit cursor-pointer items-center gap-2 rounded-md px-3 font-semibold focus-visible:outline-2 focus-visible:outline-offset-2";
const percent = new Intl.NumberFormat("vi-VN", { style: "percent", maximumFractionDigits: 1 });
const coefficient = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });

export function AssessmentItemAnalysis() {
  const { assessmentId = "", publicationId = "" } = useParams();
  const { state, retry, session, workspaceId } = useItemAnalysis(assessmentId, publicationId);
  const report = state.status === "ready" ? state.report : null;
  const retrying = state.status === "retrying";
  return (
    <section className="grid min-w-0 gap-5" aria-labelledby="item-analysis-title">
      <header className="border-brand/25 bg-brand-soft min-w-0 rounded-xl border p-4 sm:p-6">
        <Link
          to={`/assessments?assessmentId=${encodeURIComponent(assessmentId)}`}
          className={link}
          data-testid="item-analysis-back"
        >
          ‹ Về bài đánh giá
        </Link>
        <h1 id="item-analysis-title" className="font-display text-ink mt-2 text-2xl font-semibold">
          Phân tích câu hỏi
        </h1>
        {report && (
          <p className="text-muted wrap-anywhere mt-2">
            {report.title} · Bản phát hành {report.revisionNumber}
          </p>
        )}
      </header>

      {state.status === "loading" && <Notice>Đang tải báo cáo…</Notice>}
      {state.status === "forbidden" && (
        <Notice error>Bạn không có quyền xem báo cáo trong không gian này.</Notice>
      )}
      {state.status === "missing" && (
        <Notice error>Không tìm thấy bản phát hành trong không gian này.</Notice>
      )}
      {(state.status === "error" || retrying) && (
        <Notice error={!retrying}>
          {!retrying && <p className="mb-3">Không thể tải báo cáo.</p>}
          <Button
            type="button"
            className="assessment-button assessment-button-primary enabled:cursor-pointer enabled:active:translate-y-px disabled:cursor-wait"
            disabled={retrying}
            onClick={retry}
          >
            {retrying ? "Đang tải lại báo cáo…" : "Thử lại"}
          </Button>
        </Notice>
      )}
      {report?.dataSourceStatus === "NOT_CONNECTED" && (
        <Notice>Chưa có dữ liệu chấm để phân tích</Notice>
      )}
      {report?.dataSourceStatus === "CONNECTED" && (
        <>
          <section className={panel} aria-labelledby="item-analysis-blueprint">
            <h2
              id="item-analysis-blueprint"
              className="text-ink flex items-center gap-2 font-semibold"
            >
              <IconGrid className="text-brand size-5" /> Độ phủ ma trận
            </h2>
            {report.blueprintCoverage ? (
              <>
                <p className="text-muted mt-1 text-sm">
                  Ma trận phiên bản {report.blueprintCoverage.blueprintVersion} · Số câu phát hành /
                  yêu cầu
                </p>
                <ul className="mt-3 grid min-w-0 gap-2 sm:grid-cols-2">
                  {report.blueprintCoverage.cells.map((cell) => (
                    <li
                      key={cell.position}
                      className="border-line flex min-w-0 flex-wrap items-start justify-between gap-2 rounded-lg border p-3"
                    >
                      <div className="wrap-anywhere min-w-0 flex-1">
                        <p className="font-medium">
                          {cell.conceptLabel ?? "Khái niệm không còn hiển thị"}
                        </p>
                        <p className="text-muted text-sm">
                          {cognitiveLevelLabels[cell.cognitiveLevel]}
                        </p>
                      </div>
                      <span className="bg-brand-soft text-brand shrink-0 rounded-full px-2 py-1 text-sm font-semibold">
                        {cell.publishedCount}/{cell.requestedCount}
                      </span>
                    </li>
                  ))}
                </ul>
              </>
            ) : (
              <p className="text-muted mt-2">Bản phát hành này không có ma trận đã ghim.</p>
            )}
          </section>

          {report.statistics.attemptSampleSize === 0 ? (
            <Notice>Chưa có lượt làm bài đã chấm hợp lệ.</Notice>
          ) : (
            <section className="grid min-w-0 gap-3" aria-labelledby="item-analysis-items">
              <div className={panel}>
                <h2
                  id="item-analysis-items"
                  className="text-ink flex items-center gap-2 font-semibold"
                >
                  <IconInfo className="text-brand size-5" /> Kết quả từng câu
                </h2>
                <p className="text-muted mt-1">
                  {report.statistics.attemptSampleSize} lượt làm bài có kết quả hợp lệ
                </p>
              </div>
              {report.statistics.items.map((item, index) => (
                <QuestionResult
                  key={`${report.publicationId}:${item.question.questionId}`}
                  item={item}
                  position={index + 1}
                  session={session}
                  workspaceId={workspaceId}
                />
              ))}
            </section>
          )}
        </>
      )}
    </section>
  );
}

function Notice({ children, error = false }: { children: ReactNode; error?: boolean }) {
  const Icon = error ? IconAlert : IconInfo;
  return (
    <div className={`${panel} flex items-start gap-3`} role={error ? "alert" : "status"}>
      <Icon className={error ? "text-danger size-5" : "text-brand size-5"} />
      <div className="wrap-anywhere min-w-0">{children}</div>
    </div>
  );
}

function QuestionResult({
  item,
  position,
  session,
  workspaceId,
}: {
  item: ItemAnalysisItem;
  position: number;
  session: LoginSession | null | undefined;
  workspaceId: string | undefined;
}) {
  const { question, distribution } = item;
  const [open, setOpen] = useState(position === 1);
  const renderContent = (value: string) =>
    session && workspaceId ? (
      <QuestionContent value={value} session={session} workspaceId={workspaceId} />
    ) : (
      value
    );
  return (
    <article className={panel}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="text-ink font-semibold">
          Câu {position} · Phiên bản {question.questionVersion}
        </h3>
        <span
          className={`rounded-full px-2.5 py-1 text-sm font-medium ${item.confidence === "SUFFICIENT_SAMPLE" ? "bg-brand-soft text-brand" : "bg-attention/20 text-ink"}`}
        >
          {confidenceLabels[item.confidence]}
        </span>
      </div>
      <dl className="mt-3 grid gap-2 sm:grid-cols-3">
        <Metric label="Cỡ mẫu" value={String(item.sampleSize)} />
        <Metric
          label="Độ khó · Tỷ lệ đúng"
          value={item.correctRate === null ? "Chưa đủ dữ liệu" : percent.format(item.correctRate)}
        />
        <Metric
          label="Độ phân biệt"
          value={
            item.discrimination === null ? "Chưa xác định" : coefficient.format(item.discrimination)
          }
          note={`${item.discriminationSampleSize} lượt đủ điểm từng câu`}
        />
      </dl>
      {item.flags.length > 0 && (
        <ul className="text-ink bg-attention/20 mt-3 space-y-1 rounded-lg p-3 text-sm">
          {item.flags.map((flag) => (
            <li className="flex items-start gap-2" key={flag}>
              <IconAlert className="text-ink mt-0.5 size-4" /> <span>{flagLabels[flag]}</span>
            </li>
          ))}
        </ul>
      )}
      <details
        className="border-line group mt-3 min-w-0 border-t pt-2"
        open={open}
        onToggle={(event) => setOpen(event.currentTarget.open)}
      >
        <summary className={`${link} list-none`}>
          <span aria-hidden="true" className="inline-block group-open:rotate-90">
            ›
          </span>
          Chi tiết câu {position} · Phiên bản {question.questionVersion}
        </summary>
        {open && (
          <div className="text-ink wrap-anywhere mt-2 min-w-0 [&_.katex-display]:overflow-x-auto">
            {renderContent(question.content)}
          </div>
        )}
        {open && distribution && (
          <div className="mt-4 min-w-0">
            <h4 className="text-ink font-semibold">Phân bố lựa chọn</h4>
            <ul className="mt-2 space-y-2">
              {distribution.choices.map(({ option, count }, index) => (
                <li
                  className="bg-brand-soft/60 grid min-w-0 gap-1 rounded-md px-3 py-2 sm:grid-cols-[minmax(0,1fr)_auto]"
                  key={option.optionId}
                >
                  <div className="wrap-anywhere min-w-0">
                    <span className="text-brand text-sm font-semibold">Phương án {index + 1}</span>
                    {renderContent(option.content)}
                  </div>
                  <span className="text-ink font-semibold">{count} lượt</span>
                </li>
              ))}
              {distribution.statements.map(
                ({ option, trueCount, falseCount, omittedCount }, index) => (
                  <li
                    className="border-line wrap-anywhere min-w-0 rounded-md border px-3 py-2"
                    key={option.optionId}
                  >
                    <span className="text-brand text-sm font-semibold">Mệnh đề {index + 1}</span>
                    {renderContent(option.content)}
                    <p>
                      Chọn đúng {trueCount} · Chọn sai {falseCount} · Bỏ trống {omittedCount}
                    </p>
                  </li>
                ),
              )}
            </ul>
            {distribution.omittedCount !== null && (
              <p className="text-muted mt-2 text-sm">Bỏ trống {distribution.omittedCount} lượt</p>
            )}
            {Boolean(distribution.unknownCount) && (
              <p className="text-muted mt-1 text-sm">
                Không khớp phương án {distribution.unknownCount} lượt
              </p>
            )}
          </div>
        )}
      </details>
    </article>
  );
}

function Metric({ label, value, note }: { label: string; value: string; note?: string }) {
  return (
    <div className="border-line min-w-0 rounded-lg border px-3 py-2">
      <dt className="text-muted text-sm">{label}</dt>
      <dd className="text-ink font-semibold">{value}</dd>
      {note && <dd className="text-muted text-xs">{note}</dd>}
    </div>
  );
}
