"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { api, ApiError, type TrackDetail, type TrackSummary } from "@/lib/api";

function toSummary(detail: TrackDetail): TrackSummary {
  return {
    id: detail.id,
    title: detail.title,
    goal: detail.goal,
    itemCount: detail.items.length,
    completedCount: detail.items.filter((item) => item.completedAt !== null).length,
    nextItem: detail.items.find((item) => item.completedAt === null) ?? null,
    createdAt: detail.createdAt,
    updatedAt: detail.updatedAt,
  };
}

function percent(track: TrackSummary): number {
  if (track.itemCount === 0) return 0;
  return Math.round((track.completedCount / track.itemCount) * 100);
}

export function TracksList() {
  const [tracks, setTracks] = useState<TrackSummary[] | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [title, setTitle] = useState("");
  const [goal, setGoal] = useState("");
  const [creating, setCreating] = useState(false);
  const [createError, setCreateError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setTracks(await api<TrackSummary[]>("/api/tracks"));
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) return;
      setError("Could not load your tracks.");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  async function create(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmedTitle = title.trim();
    if (!trimmedTitle || creating) return;
    setCreating(true);
    setCreateError(null);
    try {
      const detail = await api<TrackDetail>("/api/tracks", {
        method: "POST",
        body: JSON.stringify({
          title: trimmedTitle,
          goal: goal.trim() || null,
        }),
      });
      const summary = toSummary(detail);
      setTracks((current) => [summary, ...(current ?? [])]);
      setTitle("");
      setGoal("");
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) return;
      setCreateError("Could not create this track.");
    } finally {
      setCreating(false);
    }
  }

  return (
    <section id="tracks" aria-labelledby="tracks-heading" className="space-y-5">
      <div>
        <p className="font-mono text-[11px] uppercase tracking-widest text-gold-600">
          Guided reading
        </p>
        <h2 id="tracks-heading" className="mt-1 text-2xl font-semibold tracking-tight text-zinc-900">
          Tracks
        </h2>
        <p className="mt-2 max-w-xl text-sm leading-6 text-zinc-600">
          Group a few articles toward a goal. Work through them at your pace and mark each
          one complete as it clicks.
        </p>
      </div>

      <div className="grid gap-5 lg:grid-cols-[1.35fr_1fr]">
        <div className="space-y-3">
          {error ? (
            <div
              role="alert"
              className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700"
            >
              <span>{error}</span>
              <button
                type="button"
                onClick={() => void load()}
                className="font-semibold underline underline-offset-2"
              >
                Try again
              </button>
            </div>
          ) : null}

          {loading ? (
            <>
              <div className="h-32 animate-pulse rounded-2xl border border-zinc-200 bg-white" />
              <div className="h-32 animate-pulse rounded-2xl border border-zinc-200 bg-white" />
            </>
          ) : tracks === null ? null : tracks.length === 0 ? (
            <div className="rounded-2xl border border-dashed border-zinc-300 bg-white/70 p-8 text-center">
              <h3 className="text-xl font-semibold tracking-tight text-zinc-900">
                No tracks yet
              </h3>
              <p className="mx-auto mt-2 max-w-sm text-sm leading-6 text-zinc-600">
                Start with a goal that&apos;s been on your mind. A track can hold as few as
                two or three articles.
              </p>
            </div>
          ) : (
            tracks.map((track) => {
              const progress = percent(track);
              return (
                <article
                  key={track.id}
                  className="rounded-2xl border border-zinc-200 bg-white p-5 shadow-sm"
                >
                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0">
                      <h3 className="text-lg font-semibold leading-snug tracking-tight text-zinc-900">
                        <Link href={`/tracks/${track.id}`} className="hover:text-brand-700">
                          {track.title}
                        </Link>
                      </h3>
                      {track.goal ? (
                        <p className="mt-1 text-sm leading-6 text-zinc-600">{track.goal}</p>
                      ) : null}
                    </div>
                    <Link
                      href={`/tracks/${track.id}`}
                      aria-label={`Open track ${track.title}`}
                      className="shrink-0 rounded-lg border border-zinc-300 bg-white px-3 py-1.5 text-xs font-medium text-zinc-700 transition-colors hover:border-brand-300 hover:text-brand-800"
                    >
                      Open
                    </Link>
                  </div>

                  <div className="mt-4">
                    <div className="flex items-center justify-between text-xs text-zinc-500">
                      <span>
                        {track.completedCount} of {track.itemCount} complete
                      </span>
                      <span className="font-mono text-[11px] text-zinc-400">{progress}%</span>
                    </div>
                    <div className="mt-1.5 h-1.5 overflow-hidden rounded-full bg-zinc-100">
                      <div
                        className="h-full rounded-full bg-brand-900 transition-[width]"
                        style={{ width: `${progress}%` }}
                      />
                    </div>
                  </div>

                  {track.nextItem ? (
                    <p className="mt-3 text-sm text-zinc-500">
                      Next: <span className="font-medium text-zinc-800">{track.nextItem.title}</span>
                    </p>
                  ) : track.itemCount > 0 ? (
                    <p className="mt-3 text-sm text-emerald-700">All articles complete</p>
                  ) : (
                    <p className="mt-3 text-sm text-zinc-500">
                      No articles yet. Open the track to add from an article or suggestions.
                    </p>
                  )}
                </article>
              );
            })
          )}
        </div>

        <form
          onSubmit={(event) => void create(event)}
          aria-label="Create a track"
          className="h-fit rounded-2xl border border-zinc-200 bg-white p-5 shadow-sm sm:p-6"
        >
          <p className="font-mono text-[11px] uppercase tracking-widest text-gold-600">
            New track
          </p>
          <h3 className="mt-1 text-xl font-semibold tracking-tight text-zinc-900">
            Start a track
          </h3>
          <p className="mt-2 text-sm leading-6 text-zinc-600">
            Give it a short title and, if helpful, the reason you&apos;re reading.
          </p>

          <div className="mt-5 space-y-4">
            <div>
              <label
                htmlFor="track-title"
                className="block text-sm font-medium text-zinc-700"
              >
                Track title
              </label>
              <input
                id="track-title"
                value={title}
                onChange={(event) => setTitle(event.target.value)}
                required
                maxLength={120}
                placeholder="e.g. Caching and consistency"
                className="mt-1.5 w-full rounded-xl border border-zinc-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
              />
            </div>
            <div>
              <label
                htmlFor="track-goal"
                className="block text-sm font-medium text-zinc-700"
              >
                Goal (optional)
              </label>
              <textarea
                id="track-goal"
                value={goal}
                onChange={(event) => setGoal(event.target.value)}
                rows={3}
                maxLength={500}
                placeholder="What do you want to understand?"
                className="mt-1.5 w-full resize-y rounded-xl border border-zinc-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
              />
            </div>
            {createError ? (
              <p role="alert" className="text-sm text-red-600">
                {createError}
              </p>
            ) : null}
            <button
              type="submit"
              disabled={creating || !title.trim()}
              className="w-full rounded-xl bg-brand-900 px-4 py-2.5 text-sm font-medium text-white transition-colors hover:bg-brand-800 disabled:opacity-50"
            >
              {creating ? "Creating…" : "Create track"}
            </button>
          </div>
        </form>
      </div>
    </section>
  );
}
