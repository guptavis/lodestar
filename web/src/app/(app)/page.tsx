"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { ItemCard } from "@/components/ItemCard";
import { SkeletonCard } from "@/components/SkeletonCard";
import { SummaryDrawer } from "@/components/SummaryDrawer";
import {
  api,
  ApiError,
  type ScoredItem,
  type StreamPage,
  type TrackSummary,
  type WeeklyView,
} from "@/lib/api";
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

export default function TodayPage() {
  const { me, error: meError } = useMe(true);
  const { dueCount, nextDueAt, weakSpotCount } = useLearningOverview();
  const weakCount = weakSpotCount ?? 0;
  const [items, setItems] = useState<ScoredItem[]>([]);
  const [itemsLoading, setItemsLoading] = useState(true);
  const [itemsError, setItemsError] = useState<string | null>(null);
  const [weekly, setWeekly] = useState<WeeklyView | null>(null);
  const [nextTrack, setNextTrack] = useState<{
    track: TrackSummary;
    item: NonNullable<TrackSummary["nextItem"]>;
  } | null>(null);
  const [summary, setSummary] = useState<{
    articleId: number;
    title: string | null;
    link: string | null;
    liked: boolean;
  } | null>(null);

  useEffect(() => {
    let active = true;
    api<WeeklyView>("/api/learning/weekly")
      .then((value) => {
        if (active) setWeekly(value);
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    let active = true;
    api<TrackSummary[]>("/api/tracks")
      .then((tracks) => {
        if (!active) return;
        for (const track of tracks) {
          if (track.nextItem) {
            setNextTrack({ track, item: track.nextItem });
            return;
          }
        }
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    let active = true;
    api<StreamPage>("/api/items?page=0&size=3")
      .then((value) => {
        if (active) setItems(value.items);
      })
      .catch((cause: unknown) => {
        if (!active) return;
        if (cause instanceof ApiError && cause.status === 401) return;
        setItemsError(cause instanceof Error ? cause.message : "Could not load your stream");
      })
      .finally(() => {
        if (active) setItemsLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  async function feedback(articleId: number, action: "like" | "none" | "hide" | "dislike") {
    if (action === "hide" || action === "dislike") {
      setItems((current) => current.filter((item) => item.articleId !== articleId));
    } else {
      setItems((current) =>
        current.map((item) =>
          item.articleId === articleId
            ? { ...item, feedback: action === "like" ? "like" : null }
            : item,
        ),
      );
    }
    try {
      await api(`/api/items/${articleId}/feedback`, {
        method: "POST",
        body: JSON.stringify({ action }),
      });
    } catch {
      // The next stream load will reconcile feedback.
    }
  }

  if (meError) return <p className="text-sm text-red-600">{meError}</p>;
  if (!me) return <p className="text-sm text-zinc-500">Loading today…</p>;

  const nextDue = formatNextDue(nextDueAt);

  return (
    <section className="space-y-8">
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-end">
        <div>
          <p className="font-mono text-[11px] uppercase tracking-widest text-gold-600">
            Your learning day
          </p>
          <h1 className="mt-1 text-3xl font-semibold tracking-tight text-zinc-900">Today</h1>
          <p className="mt-2 max-w-xl text-sm leading-6 text-zinc-600">
            A calm place to remember what you read and find the next useful idea.
          </p>
        </div>
        <Link
          href="/stream"
          className="inline-flex w-fit items-center gap-2 rounded-xl border border-zinc-300 bg-white px-4 py-2 text-sm font-medium text-zinc-700 transition-colors hover:border-brand-300 hover:text-brand-800"
        >
          Open stream
        </Link>
      </div>

      <div className="rounded-2xl border border-brand-100 bg-brand-950 px-6 py-7 text-white shadow-sm sm:px-8">
        {dueCount > 0 ? (
          <div className="flex flex-col justify-between gap-5 sm:flex-row sm:items-center">
            <div>
              <p className="font-mono text-[11px] uppercase tracking-widest text-gold-300">
                Due now
              </p>
              <h2 className="mt-2 text-2xl font-semibold tracking-tight">
                {dueCount} {dueCount === 1 ? "question" : "questions"} due
              </h2>
              <p className="mt-2 max-w-md text-sm leading-6 text-brand-100">
                Recall is the shortest path from reading to knowing. Start with a few.
              </p>
            </div>
            <Link
              href="/review"
              className="inline-flex shrink-0 items-center justify-center rounded-xl bg-gold-400 px-5 py-2.5 text-sm font-semibold text-brand-950 transition-colors hover:bg-gold-300"
            >
              Start review
            </Link>
          </div>
        ) : (
          <div className="flex flex-col justify-between gap-5 sm:flex-row sm:items-center">
            <div>
              <p className="font-mono text-[11px] uppercase tracking-widest text-gold-300">
                Review
              </p>
              <h2 className="mt-2 text-2xl font-semibold tracking-tight">You&apos;re caught up</h2>
              <p className="mt-2 max-w-md text-sm leading-6 text-brand-100">
                {nextDue
                  ? `The next review is scheduled for ${nextDue}.`
                  : "Check your recall on an article to start building your review queue."}
                {weakCount > 0
                  ? ` ${weakCount} weak ${weakCount === 1 ? "spot is" : "spots are"} ready to practice.`
                  : ""}
              </p>
            </div>
            {weakCount > 0 ? (
              <div className="flex shrink-0 flex-wrap gap-2">
                <Link
                  href="/review?mode=practice"
                  className="inline-flex shrink-0 items-center justify-center rounded-xl bg-white px-5 py-2.5 text-sm font-semibold text-brand-950 transition-colors hover:bg-brand-50"
                >
                  Practice weak spots
                </Link>
                <Link
                  href="/stream"
                  className="inline-flex shrink-0 items-center justify-center rounded-xl border border-white/25 px-5 py-2.5 text-sm font-semibold text-white transition-colors hover:bg-white/10"
                >
                  Read something new
                </Link>
              </div>
            ) : (
              <Link
                href="/stream"
                className="inline-flex shrink-0 items-center justify-center rounded-xl bg-white px-5 py-2.5 text-sm font-semibold text-brand-950 transition-colors hover:bg-brand-50"
              >
                Read something new
              </Link>
            )}
          </div>
        )}
      </div>

      {nextTrack ? (
        <section
          aria-labelledby="today-next-up-heading"
          className="rounded-2xl border border-zinc-200 bg-white p-6 shadow-sm sm:p-7"
        >
          <div className="flex flex-col justify-between gap-5 sm:flex-row sm:items-center">
            <div className="min-w-0">
              <p className="font-mono text-[11px] uppercase tracking-widest text-gold-600">
                Track
              </p>
              <h2
                id="today-next-up-heading"
                className="mt-1.5 text-xl font-semibold tracking-tight text-zinc-900"
              >
                Next up
              </h2>
              <h3 className="mt-2 text-lg font-semibold leading-snug tracking-tight text-brand-900">
                {nextTrack.item.title}
              </h3>
              <p className="mt-1 text-sm text-zinc-500">{nextTrack.track.title}</p>
            </div>
            <Link
              href={`/tracks/${nextTrack.track.id}`}
              className="inline-flex shrink-0 items-center justify-center rounded-xl bg-brand-900 px-4 py-2.5 text-sm font-medium text-white transition-colors hover:bg-brand-800"
            >
              Continue track
            </Link>
          </div>
        </section>
      ) : null}

      {weekly && weekly.sourceCount > 0 ? (
        <section
          aria-labelledby="today-weekly-heading"
          className="rounded-2xl border border-zinc-200 bg-white p-6 shadow-sm sm:p-7"
        >
          <div className="flex flex-col justify-between gap-5 sm:flex-row sm:items-center">
            <div>
              <p className="font-mono text-[11px] uppercase tracking-widest text-gold-600">
                This week
              </p>
              <h2
                id="today-weekly-heading"
                className="mt-1.5 text-xl font-semibold tracking-tight text-zinc-900"
              >
                {weekly.synthesis?.headline ?? "Your week is ready to synthesize"}
              </h2>
              <p className="mt-2 max-w-xl text-sm leading-6 text-zinc-600">
                {weekly.synthesis?.overview ??
                  `${weekly.articleCount} ${weekly.articleCount === 1 ? "article" : "articles"} and ${weekly.reviewCount} ${weekly.reviewCount === 1 ? "recall answer" : "recall answers"} are waiting for a weekly synthesis.`}
              </p>
              {weekly.state === "stale" ? (
                <p className="mt-2 text-xs font-medium text-gold-700">
                  New activity since this synthesis was generated.
                </p>
              ) : null}
            </div>
            <Link
              href="/learn"
              className="inline-flex shrink-0 items-center justify-center rounded-xl border border-zinc-300 bg-white px-4 py-2.5 text-sm font-medium text-zinc-700 transition-colors hover:border-brand-300 hover:text-brand-800"
            >
              {weekly.synthesis ? "Open weekly synthesis" : "Synthesize week"}
            </Link>
          </div>
        </section>
      ) : null}

      <div className="space-y-3">
        <div className="flex items-end justify-between gap-3">
          <div>
            <h2 className="text-xl font-semibold tracking-tight text-zinc-900">
              Fresh from your stream
            </h2>
            <p className="mt-1 text-sm text-zinc-500">A few ranked picks for right now.</p>
          </div>
          <Link
            href="/stream"
            className="text-sm font-medium text-brand-700 hover:text-brand-900 hover:underline"
          >
            View all
          </Link>
        </div>

        {itemsError ? (
          <p role="alert" className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">
            {itemsError}
          </p>
        ) : null}

        {itemsLoading ? (
          <div className="space-y-2">
            <SkeletonCard />
            <SkeletonCard />
          </div>
        ) : items.length === 0 ? (
          <div className="rounded-2xl border border-dashed border-zinc-300 bg-white/60 p-10 text-center">
            <p className="text-sm text-zinc-600">
              No fresh articles yet. Add a few feeds and Lodestar will fill this space.
            </p>
            <Link
              href="/feeds"
              className="mt-4 inline-flex rounded-xl bg-brand-900 px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-brand-800"
            >
              Manage feeds
            </Link>
          </div>
        ) : (
          <div className="space-y-2">
            {items.map((item) => (
              <ItemCard
                key={item.articleId}
                item={item}
                onFeedback={(action) => feedback(item.articleId, action)}
                onSummarize={() =>
                  setSummary({
                    articleId: item.articleId,
                    title: item.title,
                    link: item.link,
                    liked: item.feedback === "like",
                  })
                }
              />
            ))}
          </div>
        )}
      </div>

      {summary ? (
        <SummaryDrawer
          articleId={summary.articleId}
          title={summary.title}
          link={summary.link}
          liked={summary.liked}
          onFeedback={(action) => feedback(summary.articleId, action)}
          onClose={() => setSummary(null)}
        />
      ) : null}
    </section>
  );
}
