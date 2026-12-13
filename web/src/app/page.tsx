"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useCallback, useEffect, useMemo, useRef, useState } from "react";
import { FilterBar } from "@/components/FilterBar";
import { ItemCard } from "@/components/ItemCard";
import { Star } from "@/components/Logo";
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
    <Suspense fallback={<p className="text-sm text-stone-500">Loading your stream…</p>}>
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
  const since = urlSince !== null ? urlSince : hoursToSince(prefs.dateWindow);

  const [feeds, setFeeds] = useState<Feed[]>([]);
  const [items, setItems] = useState<ScoredItem[]>([]);
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(true);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const loadingRef = useRef(false);
  const requestSeq = useRef(0);
  const sentinel = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    let active = true;
    api<Feed[]>("/api/feeds")
      .then((value) => { if (active) setFeeds(value); })
      .catch(() => {});
    return () => { active = false; };
  }, []);

  const loadPage = useCallback(async (nextPage: number) => {
    const seq = ++requestSeq.current;
    loadingRef.current = true;
    setLoading(true);
    setError(null);
    const query = new URLSearchParams({
      minScore: String(minScore),
      page: String(nextPage),
      size: "20",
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
        loadingRef.current = false;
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

  useEffect(() => {
    const target = sentinel.current;
    if (!target || !hasMore) return;
    const observer = new IntersectionObserver((entries) => {
      if (entries[0].isIntersecting && !loadingRef.current) {
        void loadPage(page + 1);
      }
    }, { rootMargin: "200px" });
    observer.observe(target);
    return () => observer.disconnect();
  }, [hasMore, loadPage, page, loading]);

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

  async function feedback(articleId: number, action: "like" | "none" | "hide") {
    if (action === "hide") {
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
    return <p className="text-sm text-stone-500">Loading your stream…</p>;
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
          className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700"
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

      {items.length === 0 && !loading ? (
        <div className="rounded-2xl border border-dashed border-stone-300 bg-white/50 p-12 text-center">
          <span className="mx-auto flex h-12 w-12 items-center justify-center rounded-2xl bg-brand-50 text-brand-500">
            <Star className="h-5 w-5" />
          </span>
          <h2 className="mt-4 font-serif text-xl font-semibold text-stone-900">
            Nothing here yet
          </h2>
          <p className="mx-auto mt-2 max-w-sm text-sm text-stone-600">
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
            />
          ))}
        </div>
      )}

      {loading ? (
        <div className="flex items-center justify-center gap-2 py-4 text-sm text-stone-500">
          <span className="h-4 w-4 animate-spin rounded-full border-2 border-stone-300 border-t-brand-500" />
          Loading…
        </div>
      ) : null}
      <div ref={sentinel} aria-hidden className="h-4" />
      {!hasMore && items.length > 0 ? (
        <p className="pb-8 text-center text-xs text-stone-500">You are all caught up.</p>
      ) : null}
    </section>
  );
}
