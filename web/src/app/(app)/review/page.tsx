"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { Suspense, useCallback, useEffect, useState } from "react";
import {
  api,
  ApiError,
  type AnswerResult,
  type PracticeQueue,
  type RecallHealth,
  type ReviewQueue,
} from "@/lib/api";
import { useLearningOverview } from "@/lib/learning-overview";
import { masteryLabel } from "@/lib/mastery";
import { useMe } from "@/lib/useMe";

function formatNextDue(value: string | null): string | null {
  if (!value) return null;
  return new Date(value).toLocaleDateString(undefined, {
    weekday: "short",
    month: "short",
    day: "numeric",
  });
}

function ReviewLoading() {
  return (
    <section className="mx-auto max-w-2xl space-y-4">
      <div className="h-8 w-36 animate-pulse rounded bg-zinc-200" />
      <div className="h-56 animate-pulse rounded-2xl border border-zinc-200 bg-white" />
    </section>
  );
}

function ReviewPageContent() {
  const { me, error: meError } = useMe(true);
  const { refresh } = useLearningOverview();
  const searchParams = useSearchParams();
  const initialMode = searchParams.get("mode") === "practice" ? "practice" : "review";
  const [mode, setMode] = useState<"review" | "practice">(initialMode);
  const [queue, setQueue] = useState<ReviewQueue | null>(null);
  const [practice, setPractice] = useState<PracticeQueue | null>(null);
  const [health, setHealth] = useState<RecallHealth | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [index, setIndex] = useState(0);
  const [selected, setSelected] = useState<number | null>(null);
  const [result, setResult] = useState<AnswerResult | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [answeredCount, setAnsweredCount] = useState(0);
  const [correctCount, setCorrectCount] = useState(0);
  const [completed, setCompleted] = useState(false);

  const resetSession = useCallback(() => {
    setIndex(0);
    setSelected(null);
    setResult(null);
    setAnsweredCount(0);
    setCorrectCount(0);
    setCompleted(false);
    setError(null);
  }, []);

  const loadRecallHealth = useCallback(async () => {
    try {
      setHealth(await api<RecallHealth>("/api/learning/recall-health"));
    } catch {
      // Recall health is supplementary; the due queue still works without it.
    }
  }, []);

  const loadReviewQueue = useCallback(async () => {
    setMode("review");
    setLoading(true);
    setError(null);
    try {
      setQueue(await api<ReviewQueue>("/api/review?limit=10"));
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) return;
      setError(cause instanceof Error ? cause.message : "Could not load your review queue");
    } finally {
      setLoading(false);
    }
  }, []);

  const loadPracticeQueue = useCallback(async () => {
    setMode("practice");
    setLoading(true);
    setError(null);
    try {
      setPractice(await api<PracticeQueue>("/api/review/practice?limit=10"));
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) return;
      setError(cause instanceof Error ? cause.message : "Could not load weak spots");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadRecallHealth();
    if (initialMode === "practice") {
      void loadPracticeQueue();
    } else {
      void loadReviewQueue();
    }
  }, [initialMode, loadPracticeQueue, loadRecallHealth, loadReviewQueue]);

  const isPractice = mode === "practice";
  const cards = isPractice ? practice?.cards ?? [] : queue?.cards ?? [];
  const card = cards[index];
  const currentMastery = result?.masteryLevel ?? card?.masteryLevel;

  async function submit() {
    if (selected === null || !card || submitting || result) return;
    setSubmitting(true);
    setError(null);
    try {
      const response = await api<AnswerResult>(
        `/api/learning/questions/${card.questionId}/answer`,
        {
          method: "POST",
          body: JSON.stringify(
            isPractice
              ? { selectedIndex: selected, practice: true }
              : { selectedIndex: selected },
          ),
        },
      );
      setResult(response);
      setAnsweredCount((current) => current + 1);
      if (response.correct) {
        setCorrectCount((current) => current + 1);
      }
      void refresh();
      void loadRecallHealth();
    } catch {
      setError("Could not check your answer. Try again.");
    } finally {
      setSubmitting(false);
    }
  }

  function next() {
    if (index + 1 >= cards.length) {
      setCompleted(true);
      return;
    }
    setIndex((current) => current + 1);
    setSelected(null);
    setResult(null);
    setError(null);
  }

  function startPractice() {
    resetSession();
    void loadPracticeQueue();
  }

  function startReview() {
    resetSession();
    void loadReviewQueue();
  }

  function retry() {
    if (isPractice) {
      void loadPracticeQueue();
    } else {
      void loadReviewQueue();
    }
  }

  if (meError) return <p className="text-sm text-red-600">{meError}</p>;
  if (!me) return <p className="text-sm text-zinc-500">Loading review…</p>;
  if (loading) return <ReviewLoading />;

  const nextDue = formatNextDue(queue?.nextDueAt ?? null);
  const isEmpty = cards.length === 0;

  return (
    <section className="mx-auto max-w-2xl space-y-6">
      <div>
        <p className="font-mono text-[11px] uppercase tracking-widest text-gold-600">
          {isPractice ? "Low-stakes recall" : "Spaced review"}
        </p>
        <h1 className="mt-1 text-3xl font-semibold tracking-tight text-zinc-900">
          {isPractice ? "Practice weak spots" : "Review"}
        </h1>
        <p className="mt-2 text-sm leading-6 text-zinc-600">
          {isPractice
            ? "Target your weakest cards. Answers update mastery, but your review schedule stays unchanged."
            : "Recall the idea before checking the answer. A few cards is enough."}
        </p>
      </div>

      {!isPractice && health && health.weakSpotCount > 0 ? (
        <div className="rounded-2xl border border-zinc-200 bg-[#fbfaf7] p-5">
          <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
            <div>
              <p className="font-mono text-[10px] uppercase tracking-widest text-gold-600">
                Recall health
              </p>
              <h2 className="mt-1 text-lg font-semibold tracking-tight text-zinc-900">
                Weak spots
              </h2>
              <p className="mt-1 text-sm leading-6 text-zinc-600">
                {`${health.weakSpotCount} ${health.weakSpotCount === 1 ? "card is" : "cards are"} ready for a short practice.`}
              </p>
            </div>
            <button
              type="button"
              onClick={startPractice}
              className="shrink-0 rounded-xl border border-brand-300 bg-white px-4 py-2 text-sm font-medium text-brand-800 transition-colors hover:border-brand-400 hover:bg-brand-50"
            >
              {`Practice ${health.weakSpotCount} weak ${health.weakSpotCount === 1 ? "spot" : "spots"}`}
            </button>
          </div>
          {health.weakAreas.length > 0 ? (
            <ul className="mt-4 space-y-2 border-t border-zinc-200 pt-4">
              {health.weakAreas.slice(0, 3).map((area) => (
                <li
                  key={`${area.articleId ?? area.title}-${area.title}`}
                  className="flex flex-col justify-between gap-1 text-sm sm:flex-row sm:items-center"
                >
                  <span className="font-medium text-zinc-800">{area.title}</span>
                  <span className="text-xs text-zinc-500">
                    {`${area.weakCount} of ${area.questionCount} questions need work`}
                  </span>
                </li>
              ))}
            </ul>
          ) : null}
        </div>
      ) : null}

      {error && !result ? (
        <div
          role="alert"
          className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700"
        >
          <span>{error}</span>
          <button
            type="button"
            onClick={retry}
            className="font-semibold underline underline-offset-2"
          >
            Try again
          </button>
        </div>
      ) : null}

      {completed ? (
        <div className="rounded-2xl border border-zinc-200 bg-white p-8 text-center shadow-sm">
          <p className="font-mono text-[11px] uppercase tracking-widest text-emerald-600">
            {isPractice ? "Practice done" : "Session done"}
          </p>
          <h2 className="mt-2 text-2xl font-semibold tracking-tight text-zinc-900">
            {isPractice ? "Practice complete" : "Review complete"}
          </h2>
          {isPractice ? (
            <p className="mx-auto mt-2 max-w-sm text-sm leading-6 text-zinc-600">
              You answered {answeredCount} {answeredCount === 1 ? "question" : "questions"} and got{" "}
              {correctCount} right. Your review schedule is unchanged.
            </p>
          ) : (
            <p className="mx-auto mt-2 max-w-sm text-sm leading-6 text-zinc-600">
              You answered {answeredCount} {answeredCount === 1 ? "question" : "questions"}. Each
              answer updated when you&apos;ll see it again.
            </p>
          )}
          <div className="mt-6 flex flex-wrap justify-center gap-2">
            {isPractice ? (
              <>
                <button
                  type="button"
                  onClick={startReview}
                  className="rounded-xl bg-brand-900 px-4 py-2.5 text-sm font-medium text-white transition-colors hover:bg-brand-800"
                >
                  Back to due review
                </button>
                <Link
                  href="/learn"
                  className="rounded-xl border border-zinc-300 bg-white px-4 py-2.5 text-sm font-medium text-zinc-700 transition-colors hover:border-brand-300 hover:text-brand-800"
                >
                  Back to Learn
                </Link>
              </>
            ) : (
              <>
                <Link
                  href="/"
                  className="rounded-xl bg-brand-900 px-4 py-2.5 text-sm font-medium text-white transition-colors hover:bg-brand-800"
                >
                  Back to Today
                </Link>
                <Link
                  href="/stream"
                  className="rounded-xl border border-zinc-300 bg-white px-4 py-2.5 text-sm font-medium text-zinc-700 transition-colors hover:border-brand-300 hover:text-brand-800"
                >
                  Read something new
                </Link>
              </>
            )}
          </div>
        </div>
      ) : isEmpty ? (
        <div className="rounded-2xl border border-dashed border-zinc-300 bg-white/70 p-8 text-center">
          <h2 className="text-xl font-semibold tracking-tight text-zinc-900">
            {isPractice ? "No weak spots right now" : "Nothing due right now"}
          </h2>
          <p className="mx-auto mt-2 max-w-sm text-sm leading-6 text-zinc-600">
            {isPractice
              ? "Your recall is holding up. Come back after a few more reviews."
              : nextDue
                ? `Your next review is scheduled for ${nextDue}.`
                : "Check your recall on an article to add questions to your review queue."}
          </p>
          <div className="mt-6 flex flex-wrap justify-center gap-2">
            {isPractice ? (
              <button
                type="button"
                onClick={startReview}
                className="rounded-xl bg-brand-900 px-4 py-2.5 text-sm font-medium text-white transition-colors hover:bg-brand-800"
              >
                Back to review
              </button>
            ) : (
              <>
                <Link
                  href="/stream"
                  className="rounded-xl bg-brand-900 px-4 py-2.5 text-sm font-medium text-white transition-colors hover:bg-brand-800"
                >
                  Read something new
                </Link>
                <button
                  type="button"
                  onClick={startReview}
                  className="rounded-xl border border-zinc-300 bg-white px-4 py-2.5 text-sm font-medium text-zinc-700 transition-colors hover:border-brand-300 hover:text-brand-800"
                >
                  Check again
                </button>
              </>
            )}
          </div>
        </div>
      ) : card ? (
        <div className="space-y-5">
          <div className="flex items-center justify-between gap-3 text-xs text-zinc-500">
            <span className="font-mono uppercase tracking-widest">
              {isPractice ? "Weak spot" : "Card"} {index + 1} of {cards.length}
            </span>
            {!isPractice && queue && queue.dueCount > cards.length ? (
              <span>{queue.dueCount} due in total</span>
            ) : null}
          </div>

          <div className="rounded-2xl border border-zinc-200 bg-white p-6 shadow-sm sm:p-8">
            <div className="flex items-center justify-between gap-3">
              {card.sourceTitle ? (
                <p className="font-mono text-[10px] uppercase tracking-widest text-zinc-400">
                  From {card.sourceTitle}
                </p>
              ) : (
                <span />
              )}
              {masteryLabel(currentMastery) ? (
                <span className="font-mono text-[10px] uppercase tracking-widest text-zinc-400">
                  {masteryLabel(currentMastery)}
                </span>
              ) : null}
            </div>
            <h2 className="mt-2 text-xl font-semibold leading-snug tracking-tight text-zinc-900">
              {card.prompt}
            </h2>

            <div className="mt-6 space-y-2">
              {card.options.map((option, position) => {
                const isSelected = selected === position;
                const isCorrectOption = result ? position === result.correctIndex : false;
                const isWrongSelection = result && isSelected && !result.correct;
                let style =
                  "border-zinc-200 bg-white text-zinc-700 hover:border-brand-300 hover:bg-brand-50/40";
                if (result) {
                  if (isCorrectOption) {
                    style = "border-emerald-400 bg-emerald-50 text-emerald-900";
                  } else if (isWrongSelection) {
                    style = "border-rose-300 bg-rose-50 text-rose-900";
                  } else {
                    style = "border-zinc-200 bg-white text-zinc-400";
                  }
                } else if (isSelected) {
                  style = "border-brand-500 bg-brand-50 text-brand-900";
                }
                return (
                  <button
                    key={position}
                    type="button"
                    disabled={Boolean(result)}
                    onClick={() => setSelected(position)}
                    aria-pressed={isSelected}
                    className={`flex w-full items-center gap-3 rounded-xl border px-4 py-3 text-left text-sm transition-colors disabled:cursor-default ${style}`}
                  >
                    <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-full border border-current/30 font-mono text-[11px]">
                      {String.fromCharCode(65 + position)}
                    </span>
                    <span>{option}</span>
                  </button>
                );
              })}
            </div>

            {error ? (
              <p role="alert" className="mt-4 text-sm text-red-600">
                {error}
              </p>
            ) : null}

            {result ? (
              <div
                role="status"
                className={`mt-5 rounded-2xl border p-4 ${
                  result.correct
                    ? "border-emerald-200 bg-emerald-50/70"
                    : "border-rose-200 bg-rose-50/70"
                }`}
              >
                <p
                  className={`text-sm font-semibold ${
                    result.correct ? "text-emerald-800" : "text-rose-800"
                  }`}
                >
                  {result.correct ? "Correct" : "Not quite"}
                </p>
                <p className="mt-1.5 text-sm leading-6 text-zinc-700">{result.explanation}</p>
                {result.sourceExcerpt ? (
                  <blockquote className="mt-3 border-l-2 border-gold-300 pl-3 text-sm italic leading-6 text-zinc-600">
                    {result.sourceExcerpt}
                  </blockquote>
                ) : null}
                {masteryLabel(result.masteryLevel) ? (
                  <p className="mt-3 font-mono text-[10px] uppercase tracking-widest text-zinc-500">
                    {`Mastery: ${masteryLabel(result.masteryLevel)}`}
                  </p>
                ) : null}
                <button
                  type="button"
                  onClick={next}
                  className="mt-4 rounded-xl bg-brand-900 px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-brand-800"
                >
                  Next question
                </button>
              </div>
            ) : (
              <button
                type="button"
                onClick={() => void submit()}
                disabled={selected === null || submitting}
                className="mt-5 rounded-xl bg-brand-900 px-5 py-2.5 text-sm font-medium text-white transition-colors hover:bg-brand-800 disabled:opacity-40"
              >
                {submitting ? "Checking…" : "Check answer"}
              </button>
            )}
          </div>
        </div>
      ) : null}
    </section>
  );
}

export default function ReviewPage() {
  return (
    <Suspense fallback={<ReviewLoading />}>
      <ReviewPageContent />
    </Suspense>
  );
}
