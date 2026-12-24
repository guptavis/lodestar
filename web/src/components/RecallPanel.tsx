"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { api, ApiError, type AnswerResult, type Quiz } from "@/lib/api";
import { useLearningOverview } from "@/lib/learning-overview";
import { masteryLabel } from "@/lib/mastery";

type LoadState = "loading" | "none" | "ready" | "error";

export function RecallPanel({ articleId }: { articleId: number }) {
  const { refresh } = useLearningOverview();
  const [quiz, setQuiz] = useState<Quiz | null>(null);
  const [loadState, setLoadState] = useState<LoadState>("loading");
  const [error, setError] = useState<string | null>(null);
  const [generating, setGenerating] = useState(false);
  const [index, setIndex] = useState(0);
  const [selected, setSelected] = useState<number | null>(null);
  const [answer, setAnswer] = useState<AnswerResult | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [finished, setFinished] = useState(false);

  useEffect(() => {
    let active = true;
    setLoadState("loading");
    setQuiz(null);
    setError(null);
    setFinished(false);
    setIndex(0);
    setSelected(null);
    setAnswer(null);
    api<Quiz>(`/api/items/${articleId}/quiz`)
      .then((value) => {
        if (!active) return;
        setQuiz(value);
        setLoadState("ready");
      })
      .catch((cause: unknown) => {
        if (!active) return;
        if (cause instanceof ApiError && cause.status === 404) {
          setLoadState("none");
        } else {
          setLoadState("error");
          setError("Could not load recall questions.");
        }
      });
    return () => {
      active = false;
    };
  }, [articleId]);

  async function generate() {
    setGenerating(true);
    setError(null);
    try {
      const value = await api<Quiz>(`/api/items/${articleId}/quiz`, { method: "POST" });
      setQuiz(value);
      setLoadState("ready");
      setIndex(0);
      setSelected(null);
      setAnswer(null);
      setFinished(false);
    } catch {
      setError("Could not create recall questions. Try again.");
      setLoadState("error");
    } finally {
      setGenerating(false);
    }
  }

  async function submit() {
    if (selected === null || !quiz || submitting || answer) return;
    const question = quiz.questions[index];
    setSubmitting(true);
    setError(null);
    try {
      const result = await api<AnswerResult>(
        `/api/learning/questions/${question.id}/answer`,
        {
          method: "POST",
          body: JSON.stringify({ selectedIndex: selected }),
        },
      );
      setAnswer(result);
      void refresh();
    } catch {
      setError("Could not check your answer. Try again.");
    } finally {
      setSubmitting(false);
    }
  }

  function next() {
    if (!quiz) return;
    if (index + 1 >= quiz.questions.length) {
      setFinished(true);
      return;
    }
    setIndex((current) => current + 1);
    setSelected(null);
    setAnswer(null);
    setError(null);
  }

  if (loadState === "loading") {
    return (
      <div className="space-y-3" aria-label="Loading recall questions">
        <div className="h-4 w-2/3 animate-pulse rounded bg-zinc-200" />
        <div className="h-10 w-full animate-pulse rounded-xl bg-zinc-100" />
        <div className="h-10 w-full animate-pulse rounded-xl bg-zinc-100" />
      </div>
    );
  }

  if (loadState === "none" || (!quiz && !generating)) {
    return (
      <div className="rounded-2xl border border-zinc-200 bg-[#fbfaf7] p-6 text-center">
        <p className="font-mono text-[11px] uppercase tracking-widest text-gold-600">
          Active recall
        </p>
        <h3 className="mt-2 text-lg font-semibold tracking-tight text-zinc-900">
          Check your recall
        </h3>
        <p className="mx-auto mt-2 max-w-sm text-sm leading-6 text-zinc-600">
          Three quick questions on the key ideas. Missed ones come back in your review queue.
        </p>
        {error ? (
          <p className="mt-3 text-sm text-red-600" role="alert">
            {error}
          </p>
        ) : null}
        <button
          type="button"
          onClick={() => void generate()}
          disabled={generating}
          className="mt-5 rounded-xl bg-brand-900 px-5 py-2.5 text-sm font-medium text-white transition-colors hover:bg-brand-800 disabled:opacity-50"
        >
          {generating ? "Preparing questions…" : "Check your recall"}
        </button>
      </div>
    );
  }

  if (!quiz) {
    return null;
  }

  if (finished) {
    return (
      <div className="rounded-2xl border border-zinc-200 bg-[#fbfaf7] p-6 text-center">
        <p className="font-mono text-[11px] uppercase tracking-widest text-emerald-600">
          Recall complete
        </p>
        <h3 className="mt-2 text-xl font-semibold tracking-tight text-zinc-900">
          Three questions added to your review
        </h3>
        <p className="mx-auto mt-2 max-w-sm text-sm leading-6 text-zinc-600">
          Your answers are now on a spaced schedule. Check your review queue when the next batch
          is due.
        </p>
        <Link
          href="/review"
          className="mt-5 inline-flex rounded-xl bg-brand-900 px-5 py-2.5 text-sm font-medium text-white transition-colors hover:bg-brand-800"
        >
          Go to Review
        </Link>
      </div>
    );
  }

  const question = quiz.questions[index];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between gap-3">
        <p className="font-mono text-[11px] uppercase tracking-widest text-gold-600">
          Question {index + 1} of {quiz.questions.length}
        </p>
        <div className="flex gap-1" aria-hidden="true">
          {quiz.questions.map((item, position) => (
            <span
              key={item.id}
              className={`h-1.5 w-5 rounded-full ${
                position < index || (position === index && answer)
                  ? "bg-brand-700"
                  : "bg-zinc-200"
              }`}
            />
          ))}
        </div>
      </div>

      <h3 className="text-lg font-semibold leading-snug tracking-tight text-zinc-900">
        {question.prompt}
      </h3>

      <div className="space-y-2">
        {question.options.map((option, position) => {
          const isSelected = selected === position;
          const isCorrectOption = answer ? position === answer.correctIndex : false;
          const isWrongSelection = answer && isSelected && !answer.correct;
          let style = "border-zinc-200 bg-white text-zinc-700 hover:border-brand-300 hover:bg-brand-50/40";
          if (answer) {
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
              key={`${question.id}-${position}`}
              type="button"
              onClick={() => {
                if (!answer) setSelected(position);
              }}
              disabled={Boolean(answer)}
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
        <p className="text-sm text-red-600" role="alert">
          {error}
        </p>
      ) : null}

      {answer ? (
        <div
          role="status"
          className={`rounded-2xl border p-4 ${
            answer.correct
              ? "border-emerald-200 bg-emerald-50/70"
              : "border-rose-200 bg-rose-50/70"
          }`}
        >
          <p
            className={`text-sm font-semibold ${
              answer.correct ? "text-emerald-800" : "text-rose-800"
            }`}
          >
            {answer.correct ? "Correct" : "Not quite"}
          </p>
          <p className="mt-1.5 text-sm leading-6 text-zinc-700">{answer.explanation}</p>
          {answer.sourceExcerpt ? (
            <blockquote className="mt-3 border-l-2 border-gold-300 pl-3 text-sm italic leading-6 text-zinc-600">
              {answer.sourceExcerpt}
            </blockquote>
          ) : null}
          {masteryLabel(answer.masteryLevel) ? (
            <p className="mt-3 font-mono text-[10px] uppercase tracking-widest text-zinc-500">
              {`Mastery: ${masteryLabel(answer.masteryLevel)}`}
            </p>
          ) : null}
          <button
            type="button"
            onClick={next}
            className="mt-4 rounded-xl bg-brand-900 px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-brand-800"
          >
            {index + 1 >= quiz.questions.length ? "Finish" : "Next question"}
          </button>
        </div>
      ) : (
        <button
          type="button"
          onClick={() => void submit()}
          disabled={selected === null || submitting}
          className="rounded-xl bg-brand-900 px-5 py-2.5 text-sm font-medium text-white transition-colors hover:bg-brand-800 disabled:opacity-40"
        >
          {submitting ? "Checking…" : "Check answer"}
        </button>
      )}
    </div>
  );
}
