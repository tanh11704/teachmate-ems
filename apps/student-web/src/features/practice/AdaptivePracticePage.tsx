import { useAuthSession } from "@teachmate/auth/react";
import { useCallback, useEffect, useRef, useState } from "react";
import { QuestionContent } from "../exam-session/QuestionContent";
import {
  fetchPracticeStep,
  type PracticeAnswer,
  type PracticeStep,
  type TopicMastery,
} from "./api";

const MAX_ITEMS = 19; // chosen by cat_sim (rule: MI-own F1 reaches 95% of the whole-bank F1)
const LEVEL_LABEL = { easy: "Dễ", medium: "Vừa", hard: "Khó" } as const;
const CONFIDENCE = [
  { value: 0.25, label: "Đoán" },
  { value: 0.5, label: "Phân vân" },
  { value: 1, label: "Chắc chắn" },
] as const;
const OPTION_LABEL = ["A", "B", "C", "D", "E", "F"];

const buttonClass =
  "border-line bg-paper text-ink enabled:hover:border-brand enabled:hover:bg-brand-soft focus-visible:outline-ink min-h-11 cursor-pointer rounded-lg border px-4 py-2 text-sm font-semibold focus-visible:outline-2 focus-visible:outline-offset-2 disabled:cursor-not-allowed disabled:opacity-50";
const primaryClass =
  "bg-brand text-white enabled:hover:brightness-110 focus-visible:outline-ink min-h-11 cursor-pointer rounded-lg px-4 py-2 text-sm font-semibold focus-visible:outline-2 focus-visible:outline-offset-2 disabled:cursor-not-allowed disabled:opacity-50";

type Feedback = { correct: boolean; answer: number; choice: number };

export function AdaptivePracticePage() {
  const accessToken = useAuthSession()?.session?.accessToken;
  const currentAccessToken = useRef(accessToken);
  const [answers, setAnswers] = useState<PracticeAnswer[]>([]);
  const [step, setStep] = useState<PracticeStep | null>(null);
  const [pending, setPending] = useState<PracticeStep | null>(null);
  const [choice, setChoice] = useState<number | null>(null);
  const [confidence, setConfidence] = useState<number | null>(null);
  const [feedback, setFeedback] = useState<Feedback | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const shownAt = useRef(Date.now());

  useEffect(() => {
    currentAccessToken.current = accessToken;
  }, [accessToken]);

  const load = useCallback(async (next: PracticeAnswer[]) => {
    setLoading(true);
    setError(null);
    try {
      return await fetchPracticeStep(next, MAX_ITEMS, currentAccessToken.current);
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
      return null;
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load([]).then((s) => {
      if (s) {
        setStep(s);
        shownAt.current = Date.now();
      }
    });
  }, [load]);

  async function submit() {
    const item = step?.nextItem;
    if (!item || choice === null) return;
    const seconds = Math.round((Date.now() - shownAt.current) / 1000);
    const next = [...answers, { itemId: item.id, choice, seconds, confidence }];
    const result = await load(next);
    if (!result) return;
    const graded = result.graded.find((g) => g.itemId === item.id);
    setAnswers(next);
    setPending(result);
    setFeedback(graded ? { correct: graded.correct, answer: graded.answer, choice } : null);
  }

  function goNext() {
    if (!pending) return;
    setStep(pending);
    setPending(null);
    setFeedback(null);
    setChoice(null);
    setConfidence(null);
    shownAt.current = Date.now();
  }

  function restart() {
    setAnswers([]);
    setPending(null);
    setFeedback(null);
    setChoice(null);
    setConfidence(null);
    void load([]).then((s) => {
      if (s) {
        setStep(s);
        shownAt.current = Date.now();
      }
    });
  }

  const shown = pending ?? step;
  // The final step selects nothing; keep naming the method that chose the items.
  const lastMethod = useRef("-");
  if (shown?.selection) lastMethod.current = shown.selection.method;
  const item = step?.nextItem ?? null;
  const correctCount = (pending ?? step)?.graded.filter((g) => g.correct).length ?? 0;

  return (
    <section
      className="flex w-full max-w-6xl flex-col gap-5 self-start"
      aria-labelledby="practice-title"
    >
      <header className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 id="practice-title" className="font-display text-ink text-2xl font-semibold">
            Luyện tập thích ứng
          </h1>
          <p className="text-muted text-sm">
            Mỗi câu được chọn theo năng lực hiện tại của bạn. Đã làm {answers.length}/{MAX_ITEMS}{" "}
            câu, đúng {correctCount}.
          </p>
        </div>
        <button type="button" className={buttonClass} onClick={restart} disabled={loading}>
          Làm lại từ đầu
        </button>
      </header>

      <p
        role="note"
        className="border-attention bg-paper text-ink rounded-lg border border-dashed px-4 py-2 text-sm"
      >
        <strong>Demo bảo vệ đồ án.</strong> Model BAKT học từ dữ liệu Eedi (chỉ dùng cho demo, không
        dùng cho học sinh thật). Bộ câu hỏi là câu demo.
      </p>

      {error && (
        <p
          role="alert"
          className="border-danger bg-danger-soft rounded-lg border px-4 py-3 text-sm"
        >
          {error}
          {!import.meta.env.PROD && (
            <>
              {" "}
              Kiểm tra lệnh <code>bakt-demo-serve</code> đang chạy.
            </>
          )}
        </p>
      )}

      <div className="grid gap-5 lg:grid-cols-[minmax(0,1fr)_22rem]">
        <article className="border-line bg-paper flex flex-col gap-4 rounded-xl border p-5">
          {!step && !error && <p role="status">Đang chọn câu đầu tiên…</p>}
          {step?.done && !pending && (
            <div className="flex flex-col gap-2">
              <h2 className="text-ink text-lg font-semibold">Hoàn thành phiên luyện tập</h2>
              <p className="text-muted text-sm">
                Bạn đã làm {answers.length} câu, đúng {correctCount}. Xem mức thành thạo bên cạnh.
              </p>
            </div>
          )}
          {item && (
            <>
              <div className="flex flex-wrap items-center gap-2 text-sm">
                <span className="text-ink font-semibold">
                  Câu {answers.length + (feedback ? 0 : 1)}
                </span>
                <span className="bg-brand-soft text-ink rounded-md px-2 py-0.5">{item.topic}</span>
                <span className="border-line text-muted rounded-md border px-2 py-0.5">
                  Mức {LEVEL_LABEL[item.level]}
                </span>
                {step?.pNext != null && (
                  <span className="text-muted ml-auto" title={`Nguồn: ${step.pNextSource}`}>
                    Khả năng làm đúng:{" "}
                    <strong className="text-ink">{Math.round(step.pNext * 100)}%</strong>
                  </span>
                )}
              </div>
              <QuestionContent content={item.stem} />
              <fieldset className="flex flex-col gap-2" disabled={!!feedback || loading}>
                <legend className="sr-only">Chọn đáp án</legend>
                {item.options.map((option, i) => {
                  const isAnswer = feedback && i === feedback.answer;
                  const isWrongPick = feedback && i === feedback.choice && !feedback.correct;
                  return (
                    <label
                      key={i}
                      className={`flex cursor-pointer items-start gap-3 rounded-lg border px-3 py-2 ${
                        isAnswer
                          ? "border-success"
                          : isWrongPick
                            ? "border-danger bg-danger-soft"
                            : choice === i
                              ? "border-brand bg-brand-soft"
                              : "border-line"
                      }`}
                    >
                      <input
                        type="radio"
                        name="option"
                        className="mt-1"
                        checked={choice === i}
                        onChange={() => setChoice(i)}
                      />
                      <span className="text-ink font-semibold">{OPTION_LABEL[i]}.</span>
                      <QuestionContent content={option} />
                      {isAnswer && (
                        <span className="text-success ml-auto text-sm font-semibold">✓ Đáp án</span>
                      )}
                      {isWrongPick && (
                        <span className="text-danger ml-auto text-sm font-semibold">
                          ✗ Bạn chọn
                        </span>
                      )}
                    </label>
                  );
                })}
              </fieldset>
              {!feedback && (
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-muted text-sm">Mức tự tin (không bắt buộc):</span>
                  {CONFIDENCE.map((c) => (
                    <button
                      key={c.value}
                      type="button"
                      aria-pressed={confidence === c.value}
                      className={`${buttonClass} min-h-9 py-1 ${confidence === c.value ? "border-brand bg-brand-soft" : ""}`}
                      onClick={() => setConfidence(confidence === c.value ? null : c.value)}
                    >
                      {c.label}
                    </button>
                  ))}
                </div>
              )}
              <div className="flex items-center gap-3">
                {feedback ? (
                  <>
                    <p
                      role="status"
                      className={
                        feedback.correct
                          ? "text-success font-semibold"
                          : "text-danger font-semibold"
                      }
                    >
                      {feedback.correct
                        ? "✓ Chính xác"
                        : `✗ Chưa đúng, đáp án là ${OPTION_LABEL[feedback.answer]}`}
                    </p>
                    <button type="button" className={`${primaryClass} ml-auto`} onClick={goNext}>
                      {pending?.done ? "Xem kết quả" : "Câu tiếp theo"}
                    </button>
                  </>
                ) : (
                  <button
                    type="button"
                    className={`${primaryClass} ml-auto`}
                    disabled={choice === null || loading}
                    onClick={() => void submit()}
                  >
                    Trả lời
                  </button>
                )}
              </div>
            </>
          )}
        </article>

        <aside
          className="border-line bg-paper flex flex-col gap-3 rounded-xl border p-5"
          aria-label="Mức thành thạo"
        >
          <h2 className="text-ink font-semibold">Mức thành thạo theo chủ đề</h2>
          {shown && <MasteryBars rows={shown.mastery} />}
          {shown && (
            <p className="text-muted text-xs">
              Thành thạo = khả năng làm đúng một câu mức vừa của chủ đề ({shown.model.masteryModel}
              ). Câu tiếp theo do CAT chọn ({shown.selection?.method ?? lastMethod.current}); khả
              năng làm đúng từ {shown.model.nextModel}. Độ khó câu:{" "}
              {shown.difficultySource?.startsWith("calibrated")
                ? "hiệu chỉnh IRT (dữ liệu giả)"
                : "theo 3 mức dễ/vừa/khó"}
              .
            </p>
          )}
        </aside>
      </div>
    </section>
  );
}

export function MasteryBars({ rows }: { rows: TopicMastery[] }) {
  return (
    <ul className="flex flex-col gap-3">
      {rows.map((m) => {
        const weak = m.nAnswered > 0 && (m.weakProb ?? 0) > 0.5;
        return (
          <li key={m.topicId} className="flex flex-col gap-1">
            <div className="flex items-baseline justify-between gap-2 text-sm">
              <span className="text-ink">{m.topic}</span>
              <span className="text-ink font-semibold tabular-nums">
                {Math.round(m.masteryPct)}%
              </span>
            </div>
            <div
              className="bg-app h-2 overflow-hidden rounded-full"
              role="meter"
              aria-label={`${m.topic}: ${Math.round(m.masteryPct)}%`}
              aria-valuemin={0}
              aria-valuemax={100}
              aria-valuenow={Math.round(m.masteryPct)}
            >
              <div className="bg-brand h-full rounded-full" style={{ width: `${m.masteryPct}%` }} />
            </div>
            <div className="text-muted flex justify-between text-xs">
              <span>{m.nAnswered} câu</span>
              {weak && <span className="text-ink font-semibold">⚠ Cần ôn</span>}
            </div>
          </li>
        );
      })}
    </ul>
  );
}
