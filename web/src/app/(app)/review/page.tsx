"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { api, ApiError, type AnswerResult, type ReviewQueue } from "@/lib/api";
import { useLearningOverview } from "@/lib/learning-overview";
import { useMe } from "@/lib/useMe";

function formatNextDue(value: string | null): string | null {
  if (!value) return null;
  return new Date(value).toLocaleDateString(undefined, {
    weekday: "short",
    month: "short",
    day: "numeric",
  });
}

export default function ReviewPage() {
  const { me, error: meError } = useMe(true);
  const { refresh } = useLearningOverview();
  const [queue, setQueue] = useState<ReviewQueue | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [index, setIndex] = useState(0);
  const [selected, setSelected] = useState<number | null>(null);
  const [result, setResult] = useState<AnswerResult | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [answeredCount, setAnsweredCount] = useState(0);
  const [completed, setCompleted] = useState(false);

  useEffect(() => {
    let active = true;
    api<ReviewQueue>("/api/review?limit=10")
      .then((value) => {
        if (active) setQueue(value);
      })
      .catch((cause: unknown) => {
        if (!active) return;
        if (cause instanceof ApiError && cause.status === 401) return;
        setError(cause instanceof Error ? cause.message : "Could not load your review queue");
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  const cards = queue?.cards ?? [];
  const card = cards[index];

  async function submit() {
    if (selected === null || !card || submitting || result) return;
    setSubmitting(true);
    setError(null);
    try {
      const response = await api<AnswerResult>(
        `/api/learning/questions/${card.questionId}/answer`,
        {
          method: "POST",
          body: JSON.stringify({ selectedIndex: selected }),
        },
      );
      setResult(response);
      setAnsweredCount((current) => current + 1);
      void refresh();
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

  function restartEmpty() {
    setIndex(0);
    setSelected(null);
    setResult(null);
    setCompleted(false);
    setError(null);
  }

  if (meError) return <p className="text-sm text-red-600">{meError}</p>;
  if (!me) return <p className="text-sm text-zinc-500">Loading review…</p>;

  if (loading) {
    return (
      <section className="mx-auto max-w-2xl space-y-4">
        <div className="h-8 w-36 animate-pulse rounded bg-zinc-200" />
        <div className="h-56 animate-pulse rounded-2xl border border-zinc-200 bg-white" />
      </section>
    );
  }

  const isEmpty = cards.length === 0;
  const nextDue = formatNextDue(queue?.nextDueAt ?? null);

  return (
    <section className="mx-auto max-w-2xl space-y-6">
      <div>
        <p className="font-mono text-[11px] uppercase tracking-widest text-gold-600">
          Spaced review
        </p>
        <h1 className="mt-1 text-3xl font-semibold tracking-tight text-zinc-900">Review</h1>
        <p className="mt-2 text-sm leading-6 text-zinc-600">
          Recall the idea before checking the answer. A few cards is enough.
        </p>
      </div>

      {error && !result ? (
        <p role="alert" className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">
          {error}
        </p>
      ) : null}

      {completed ? (
        <div className="rounded-2xl border border-zinc-200 bg-white p-8 text-center shadow-sm">
          <p className="font-mono text-[11px] uppercase tracking-widest text-emerald-600">
            Session done
          </p>
          <h2 className="mt-2 text-2xl font-semibold tracking-tight text-zinc-900">
            Review complete
          </h2>
          <p className="mx-auto mt-2 max-w-sm text-sm leading-6 text-zinc-600">
            You answered {answeredCount} {answeredCount === 1 ? "question" : "questions"}. Each
            answer updated when you&apos;ll see it again.
          </p>
          <div className="mt-6 flex flex-wrap justify-center gap-2">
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
          </div>
        </div>
      ) : isEmpty ? (
        <div className="rounded-2xl border border-dashed border-zinc-300 bg-white/70 p-8 text-center">
          <h2 className="text-xl font-semibold tracking-tight text-zinc-900">
            Nothing due right now
          </h2>
          <p className="mx-auto mt-2 max-w-sm text-sm leading-6 text-zinc-600">
            {nextDue
              ? `Your next review is scheduled for ${nextDue}.`
              : "Check your recall on an article to add questions to your review queue."}
          </p>
          <div className="mt-6 flex flex-wrap justify-center gap-2">
            <Link
              href="/stream"
              className="rounded-xl bg-brand-900 px-4 py-2.5 text-sm font-medium text-white transition-colors hover:bg-brand-800"
            >
              Read something new
            </Link>
            <button
              type="button"
              onClick={restartEmpty}
              className="rounded-xl border border-zinc-300 bg-white px-4 py-2.5 text-sm font-medium text-zinc-700 transition-colors hover:border-brand-300 hover:text-brand-800"
            >
              Check again
            </button>
          </div>
        </div>
      ) : card ? (
        <div className="space-y-5">
          <div className="flex items-center justify-between gap-3 text-xs text-zinc-500">
            <span className="font-mono uppercase tracking-widest">
              Card {index + 1} of {cards.length}
            </span>
            {queue && queue.dueCount > cards.length ? (
              <span>{queue.dueCount} due in total</span>
            ) : null}
          </div>

          <div className="rounded-2xl border border-zinc-200 bg-white p-6 shadow-sm sm:p-8">
            {card.sourceTitle ? (
              <p className="font-mono text-[10px] uppercase tracking-widest text-zinc-400">
                From {card.sourceTitle}
              </p>
            ) : null}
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
