"use client";

import { useEffect, useState } from "react";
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
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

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
              key={item.url}
              className="rounded-lg border border-zinc-200 bg-white px-4 py-3.5"
            >
              <a
                href={item.url}
                target="_blank"
                rel="noreferrer"
                className="text-[15px] font-semibold leading-snug tracking-tight text-zinc-900 transition-colors hover:text-brand-700"
              >
                {item.title}
              </a>
              <p className="mt-2 font-mono text-[11px] uppercase tracking-wider text-zinc-400">
                {item.domain ?? "news.ycombinator.com"}
                <span className="mx-1.5 text-zinc-300">·</span>
                <span className="text-zinc-500">▲ {item.score}</span>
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
    </section>
  );
}
