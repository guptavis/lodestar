"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useCallback, useEffect, useMemo, useRef, useState } from "react";
import { FilterBar } from "@/components/FilterBar";
import { ItemCard } from "@/components/ItemCard";
import { Star } from "@/components/Logo";
import { SkeletonCard } from "@/components/SkeletonCard";
import { SummaryDrawer } from "@/components/SummaryDrawer";
import { api, ApiError, type Feed, type ScoredItem, type StreamPage } from "@/lib/api";
import { hoursToSince, loadFilterPrefs, saveFilterPrefs, sinceToHours } from "@/lib/filters";
import { useMe } from "@/lib/useMe";

function mergeItems(current: ScoredItem[], incoming: ScoredItem[]): ScoredItem[] {
  const merged = new Map<number, ScoredItem>();
  for (const item of current) merged.set(item.articleId, item);
  for (const item of incoming) merged.set(item.articleId, item);
  return [...merged.values()];
}

export default function HomePage() {
  return (
    <Suspense fallback={<p className="text-sm text-zinc-500">Loading your stream…</p>}>
      <Stream />
    </Suspense>
  );
}

function Stream() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const { me, error: meError } = useMe(true);

  const prefs = useMemo(loadFilterPrefs, []);
  const urlMinScore = searchParams.get("minScore");
  const urlFeedId = searchParams.get("feedId");
  const urlSince = searchParams.get("since");

  const minScore = urlMinScore !== null ? Number(urlMinScore) : prefs.minScore;
  const feedId = urlFeedId !== null ? Number(urlFeedId) : prefs.feedId;
  const since = useMemo(
    () => (urlSince !== null ? urlSince : hoursToSince(prefs.dateWindow)),
    [urlSince, prefs.dateWindow],
  );

  const [feeds, setFeeds] = useState<Feed[]>([]);
  const [items, setItems] = useState<ScoredItem[]>([]);
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(true);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [showTop, setShowTop] = useState(false);
  const [summary, setSummary] = useState<{
    title: string | null;
    text: string | null;
    loading: boolean;
  } | null>(null);
  const requestSeq = useRef(0);

  useEffect(() => {
    let active = true;
    api<Feed[]>("/api/feeds")
      .then((value) => { if (active) setFeeds(value); })
      .catch(() => {});
    return () => { active = false; };
  }, []);

  useEffect(() => {
    const onScroll = () => setShowTop(window.scrollY > 800);
    window.addEventListener("scroll", onScroll, { passive: true });
    onScroll();
    return () => window.removeEventListener("scroll", onScroll);
  }, []);

  const loadPage = useCallback(async (nextPage: number) => {
    const seq = ++requestSeq.current;
    setLoading(true);
    setError(null);
    const query = new URLSearchParams({
      minScore: String(minScore),
      page: String(nextPage),
      size: "10",
    });
    if (feedId !== null) query.set("feedId", String(feedId));
    if (since) query.set("since", since);
    try {
      const data = await api<StreamPage>(`/api/items?${query.toString()}`);
      if (requestSeq.current !== seq) return;
      setItems((current) => nextPage === 0 ? data.items : mergeItems(current, data.items));
      setPage(nextPage);
      setHasMore(data.hasMore);
    } catch (cause) {
      if (requestSeq.current !== seq) return;
      if (cause instanceof ApiError && cause.status === 401) {
        router.replace("/login");
        return;
      }
      setError(cause instanceof Error ? cause.message : "Could not load your stream");
    } finally {
      if (requestSeq.current === seq) {
        setLoading(false);
      }
    }
  }, [feedId, minScore, router, since]);

  useEffect(() => {
    setItems([]);
    setHasMore(true);
    setPage(0);
    void loadPage(0);
  }, [loadPage]);

  function updateFilter(key: string, value: string | null) {
    const next = new URLSearchParams(searchParams.toString());
    if (value === null || value === "") {
      next.delete(key);
    } else {
      next.set(key, value);
    }
    router.replace(next.size > 0 ? `/?${next.toString()}` : "/");

    const nextMinScore = key === "minScore" ? Number(value) : minScore;
    const nextFeedId = key === "feedId" ? (value ? Number(value) : null) : feedId;
    const nextSince = key === "since" ? value : since;
    saveFilterPrefs({
      minScore: nextMinScore,
      feedId: nextFeedId,
      dateWindow: sinceToHours(nextSince),
    });
  }

  async function summarize(articleId: number, title: string | null) {
    setSummary({ title, text: null, loading: true });
    try {
      const data = await api<{ articleId: number; summary: string }>(
        `/api/items/${articleId}/summary`,
        { method: "POST" },
      );
      setSummary({ title, text: data.summary, loading: false });
    } catch {
      setSummary({ title, text: null, loading: false });
    }
  }

  async function feedback(articleId: number, action: "like" | "none" | "hide" | "dislike") {
    if (action === "hide" || action === "dislike") {
      setItems((current) => current.filter((item) => item.articleId !== articleId));
    } else {
      setItems((current) => current.map((item) =>
        item.articleId === articleId
          ? { ...item, feedback: action === "like" ? "like" : null }
          : item,
      ));
    }
    try {
      await api(`/api/items/${articleId}/feedback`, {
        method: "POST",
        body: JSON.stringify({ action }),
      });
    } catch {
      void loadPage(0);
    }
  }

  if (meError) {
    return <p className="text-sm text-red-600">{meError}</p>;
  }
  if (!me) {
    return <p className="text-sm text-zinc-500">Loading your stream…</p>;
  }

  return (
    <section className="space-y-4">
      <FilterBar
        minScore={minScore}
        feedId={feedId}
        since={since}
        feeds={feeds}
        onChange={updateFilter}
      />

      {error ? (
        <div
          role="alert"
          className="rounded-lg border border-red-200 bg-red-50 p-4 text-sm text-red-700"
        >
          {error}{" "}
          <button
            type="button"
            onClick={() => void loadPage(0)}
            className="font-semibold underline"
          >
            Retry
          </button>
        </div>
      ) : null}

      {items.length === 0 && loading ? (
        <div className="space-y-2">
          <SkeletonCard />
          <SkeletonCard />
          <SkeletonCard />
        </div>
      ) : items.length === 0 ? (
        <div className="rounded-lg border border-dashed border-zinc-300 bg-white/50 p-12 text-center">
          <span className="mx-auto flex h-12 w-12 items-center justify-center rounded-lg bg-brand-50 text-brand-500">
            <Star className="h-5 w-5" />
          </span>
          <h2 className="mt-4 text-xl font-semibold text-zinc-900">
            Nothing here yet
          </h2>
          <p className="mx-auto mt-2 max-w-sm text-sm text-zinc-600">
            {feeds.length === 0
              ? "Add a few feeds, then Lodestar will fetch and rank their articles."
              : "Ranked items appear after the next scoring pass. Try lowering the minimum relevance."}
          </p>
          <Link
            href="/feeds"
            className="mt-5 inline-block rounded-lg bg-brand-900 px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-brand-800"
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
              onSummarize={() => summarize(item.articleId, item.title)}
            />
          ))}
        </div>
      )}

      {items.length > 0 && hasMore ? (
        <div className="flex justify-center pb-4">
          <button
            type="button"
            onClick={() => void loadPage(page + 1)}
            disabled={loading}
            className="rounded-lg bg-brand-900 px-6 py-2.5 text-sm font-medium text-white shadow-sm transition-colors hover:bg-brand-800 disabled:opacity-50"
          >
            {loading ? "Loading…" : "Load more"}
          </button>
        </div>
      ) : null}

      {!hasMore && items.length > 0 ? (
        <p className="pb-8 text-center text-xs text-zinc-500">You are all caught up.</p>
      ) : null}

      {showTop ? (
        <button
          type="button"
          onClick={() => window.scrollTo({ top: 0, behavior: "smooth" })}
          aria-label="Scroll to top"
          title="Back to top"
          className="fixed bottom-6 right-6 z-30 flex h-10 w-10 items-center justify-center rounded-full bg-brand-900 text-white transition-colors hover:bg-brand-800"
        >
          <svg
            viewBox="0 0 20 20"
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            aria-hidden="true"
            className="h-4 w-4"
          >
            <path d="M10 16V4M5 9l5-5 5 5" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
        </button>
      ) : null}

      {summary ? (
        <SummaryDrawer
          title={summary.title}
          summary={summary.text}
          loading={summary.loading}
          onClose={() => setSummary(null)}
        />
      ) : null}
    </section>
  );
}
