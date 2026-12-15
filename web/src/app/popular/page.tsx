"use client";

import { useEffect, useState } from "react";
import { CardActions } from "@/components/CardActions";
import { SummaryDrawer } from "@/components/SummaryDrawer";
import { api, ApiError, type PopularItem } from "@/lib/api";
import { useMe } from "@/lib/useMe";

function timeAgo(value: string): string {
  const seconds = Math.floor((Date.now() - new Date(value).getTime()) / 1000);
  if (seconds < 60) return "just now";
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) return `${minutes}m ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours}h ago`;
  const days = Math.floor(hours / 24);
  return `${days}d ago`;
}

export default function PopularPage() {
  const { me, error: meError } = useMe();
  const [items, setItems] = useState<PopularItem[]>([]);
  const [likedIds, setLikedIds] = useState<Set<number>>(new Set());
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [summary, setSummary] = useState<{
    title: string | null;
    text: string | null;
    loading: boolean;
  } | null>(null);

  useEffect(() => {
    let active = true;
    api<PopularItem[]>("/api/popular")
      .then((value) => {
        if (active) setItems(value);
      })
      .catch((cause: unknown) => {
        if (active) {
          setError(cause instanceof ApiError ? cause.message : "Could not load popular stories");
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  async function feedback(articleId: number, action: "like" | "none" | "hide" | "dislike") {
    if (action === "hide" || action === "dislike") {
      setItems((current) => current.filter((item) => item.articleId !== articleId));
    } else {
      setLikedIds((current) => {
        const next = new Set(current);
        if (action === "like") next.add(articleId);
        else next.delete(articleId);
        return next;
      });
    }
    try {
      await api(`/api/items/${articleId}/feedback`, {
        method: "POST",
        body: JSON.stringify({ action }),
      });
    } catch {
      // ignore; the list refreshes on next load
    }
  }

  async function summarize(articleId: number, title: string) {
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

  if (meError) return <p className="text-sm text-red-600">{meError}</p>;
  if (!me) return <p className="text-sm text-zinc-500">Loading…</p>;

  return (
    <section className="space-y-4">
      <div>
        <h1 className="text-3xl font-semibold tracking-tight text-zinc-900">Popular</h1>
        <p className="mt-2 text-sm text-zinc-600">
          The best stories on Hacker News, ranked by community score.
        </p>
      </div>

      {error ? (
        <p className="text-sm text-red-600" role="alert">
          {error}
        </p>
      ) : null}

      {loading ? (
        <div className="space-y-2">
          <div className="h-16 animate-pulse rounded-lg border border-zinc-200 bg-white" />
          <div className="h-16 animate-pulse rounded-lg border border-zinc-200 bg-white" />
          <div className="h-16 animate-pulse rounded-lg border border-zinc-200 bg-white" />
        </div>
      ) : items.length === 0 ? (
        <p className="text-sm text-zinc-500">No popular stories right now.</p>
      ) : (
        <div className="space-y-2">
          {items.map((item) => (
            <article
              key={item.articleId}
              className="rounded-lg border border-zinc-200 bg-white px-4 py-3.5"
            >
              <div className="flex items-start justify-between gap-3">
                <a
                  href={item.url}
                  target="_blank"
                  rel="noreferrer"
                  className="min-w-0 flex-1 text-[15px] font-semibold leading-snug tracking-tight text-zinc-900 transition-colors hover:text-brand-700"
                >
                  {item.title}
                </a>
                <div className="flex shrink-0 items-center gap-1">
                  <span className="rounded-full bg-gold-50 px-2 py-0.5 font-mono text-xs font-semibold text-gold-600 ring-1 ring-gold-200">
                    {item.score}
                  </span>
                  <CardActions
                    liked={likedIds.has(item.articleId)}
                    onFeedback={(action) => feedback(item.articleId, action)}
                    onSummarize={() => summarize(item.articleId, item.title)}
                  />
                </div>
              </div>
              <p className="mt-2 font-mono text-[11px] uppercase tracking-wider text-zinc-400">
                {item.domain ?? "news.ycombinator.com"}
                <span className="mx-1.5 text-zinc-300">·</span>
                {item.comments} comments
                {item.submittedAt ? (
                  <>
                    <span className="mx-1.5 text-zinc-300">·</span>
                    {timeAgo(item.submittedAt)}
                  </>
                ) : null}
              </p>
            </article>
          ))}
        </div>
      )}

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
