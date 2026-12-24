"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { api, ApiError, type WeeklyView } from "@/lib/api";

function plural(count: number, singular: string): string {
  return `${count} ${singular}${count === 1 ? "" : "s"}`;
}

function formatWeek(value: string): string {
  const date = new Date(`${value}T00:00:00Z`);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleDateString(undefined, {
    month: "short",
    day: "numeric",
    timeZone: "UTC",
  });
}

function formatGenerated(value: string | null): string | null {
  if (!value) return null;
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return null;
  return date.toLocaleDateString(undefined, {
    month: "short",
    day: "numeric",
  });
}

export function WeeklySynthesisPanel() {
  const [view, setView] = useState<WeeklyView | null>(null);
  const [loading, setLoading] = useState(true);
  const [generating, setGenerating] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setView(await api<WeeklyView>("/api/learning/weekly"));
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) return;
      setError("Could not load this week's synthesis.");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  async function generate() {
    if (generating) return;
    setGenerating(true);
    setError(null);
    try {
      setView(await api<WeeklyView>("/api/learning/weekly", { method: "POST" }));
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) return;
      setError(
        cause instanceof ApiError && cause.status === 502
          ? "The synthesis could not be generated. Please try again."
          : "Could not generate this week's synthesis.",
      );
    } finally {
      setGenerating(false);
    }
  }

  return (
    <section aria-labelledby="weekly-heading" className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <p className="font-mono text-[11px] uppercase tracking-widest text-gold-600">
            Weekly synthesis
          </p>
          <h2 id="weekly-heading" className="mt-1 text-2xl font-semibold tracking-tight text-zinc-900">
            This week
          </h2>
        </div>
        {view && view.sourceCount > 0 ? (
          <p className="font-mono text-[11px] uppercase tracking-wider text-zinc-400">
            {plural(view.articleCount, "article")}
            <span className="mx-1.5 text-zinc-300">·</span>
            {plural(view.reviewCount, "recall answer")}
          </p>
        ) : null}
      </div>

      {error ? (
        <div
          role="alert"
          className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700"
        >
          <span>{error}</span>
          {!view ? (
            <button
              type="button"
              onClick={() => void load()}
              className="font-semibold underline underline-offset-2"
            >
              Try again
            </button>
          ) : null}
        </div>
      ) : null}

      {loading ? (
        <div className="space-y-3 rounded-2xl border border-zinc-200 bg-white p-8">
          <div className="h-4 w-28 animate-pulse rounded bg-zinc-200" />
          <div className="h-7 w-2/3 animate-pulse rounded bg-zinc-200" />
          <div className="h-4 w-full animate-pulse rounded bg-zinc-100" />
          <div className="h-4 w-4/5 animate-pulse rounded bg-zinc-100" />
        </div>
      ) : !view ? null : view.state === "empty" || view.sourceCount === 0 ? (
        <div className="rounded-2xl border border-dashed border-zinc-300 bg-white/70 p-8 sm:p-10">
          <p className="font-mono text-[11px] uppercase tracking-widest text-zinc-400">
            A quiet week
          </p>
          <h3 className="mt-2 text-xl font-semibold tracking-tight text-zinc-900">
            No learning activity yet
          </h3>
          <p className="mt-2 max-w-lg text-sm leading-6 text-zinc-600">
            Read an article or answer a recall question, then return for a calm synthesis
            of what connected.
          </p>
          <Link
            href="/stream"
            className="mt-5 inline-flex rounded-xl bg-brand-900 px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-brand-800"
          >
            Open stream
          </Link>
        </div>
      ) : !view.synthesis ? (
        <div className="rounded-2xl border border-zinc-200 bg-white p-8 shadow-sm sm:p-10">
          <p className="font-mono text-[11px] uppercase tracking-widest text-gold-600">
            Ready when you are
          </p>
          <h3 className="mt-2 text-2xl font-semibold tracking-tight text-zinc-900">
            Your week is ready to synthesize
          </h3>
          <p className="mt-3 max-w-xl text-sm leading-6 text-zinc-600">
            You have {plural(view.articleCount, "article")} and{" "}
            {plural(view.reviewCount, "recall answer")} from this week. Lodestar will pull out
            the themes, connections, and one question worth carrying forward.
          </p>
          <button
            type="button"
            onClick={() => void generate()}
            disabled={generating}
            className="mt-6 rounded-xl bg-brand-900 px-5 py-2.5 text-sm font-medium text-white transition-colors hover:bg-brand-800 disabled:opacity-50"
          >
            {generating ? "Synthesizing…" : "Generate synthesis"}
          </button>
        </div>
      ) : (
        <div className="space-y-4">
          {view.state === "stale" ? (
            <div
              role="status"
              className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-gold-200 bg-gold-50 px-4 py-3 text-sm text-gold-800"
            >
              <p>New activity since this synthesis was generated.</p>
              <button
                type="button"
                onClick={() => void generate()}
                disabled={generating}
                className="rounded-lg bg-brand-900 px-3.5 py-1.5 text-xs font-semibold text-white transition-colors hover:bg-brand-800 disabled:opacity-50"
              >
                {generating ? "Refreshing…" : "Refresh synthesis"}
              </button>
            </div>
          ) : null}

          <article className="overflow-hidden rounded-2xl border border-zinc-200 bg-white shadow-sm">
            <header className="bg-brand-950 px-6 py-7 text-white sm:px-8">
              <p className="font-mono text-[11px] uppercase tracking-widest text-gold-300">
                Week of {formatWeek(view.weekStart)}
              </p>
              <h3 className="mt-2 text-2xl font-semibold tracking-tight sm:text-3xl">
                {view.synthesis.headline}
              </h3>
              <p className="mt-3 max-w-2xl text-sm leading-6 text-brand-100">
                {view.synthesis.overview}
              </p>
            </header>

            <div className="space-y-8 p-6 sm:p-8">
              <section>
                <h4 className="font-mono text-[11px] uppercase tracking-widest text-zinc-400">
                  Themes
                </h4>
                <div className="mt-3 grid gap-3 sm:grid-cols-2">
                  {view.synthesis.themes.map((theme) => (
                    <div
                      key={theme.title}
                      className="rounded-xl border border-zinc-200 bg-[#faf8f4] p-4"
                    >
                      <h5 className="text-sm font-semibold tracking-tight text-zinc-900">
                        {theme.title}
                      </h5>
                      <p className="mt-1.5 text-sm leading-6 text-zinc-600">
                        {theme.summary}
                      </p>
                    </div>
                  ))}
                </div>
              </section>

              <section>
                <h4 className="font-mono text-[11px] uppercase tracking-widest text-zinc-400">
                  Connections
                </h4>
                <ul className="mt-3 space-y-2.5">
                  {view.synthesis.connections.map((connection, index) => (
                    <li key={index} className="flex gap-3 text-sm leading-6 text-zinc-700">
                      <span aria-hidden="true" className="mt-2 h-1.5 w-1.5 shrink-0 rounded-full bg-gold-400" />
                      <span>{connection}</span>
                    </li>
                  ))}
                </ul>
              </section>

              <section className="rounded-xl border border-gold-200 bg-gold-50/60 p-5">
                <h4 className="font-mono text-[11px] uppercase tracking-widest text-gold-700">
                  Carry this question
                </h4>
                <p className="mt-2 text-base font-medium leading-7 text-zinc-900">
                  {view.synthesis.nextQuestion}
                </p>
              </section>
            </div>

            <footer className="border-t border-zinc-100 px-6 py-3 text-xs text-zinc-400 sm:px-8">
              Based on {plural(view.articleCount, "article")} and{" "}
              {plural(view.reviewCount, "recall answer")}
              {formatGenerated(view.generatedAt) ? (
                <>
                  <span className="mx-1.5 text-zinc-300">·</span>
                  Generated {formatGenerated(view.generatedAt)}
                </>
              ) : null}
            </footer>
          </article>
        </div>
      )}
    </section>
  );
}
