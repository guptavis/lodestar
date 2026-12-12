"use client";

import { useState } from "react";
import { Star } from "@/components/Logo";
import { api, ApiError, type DiscoveryCandidate } from "@/lib/api";
import { useMe } from "@/lib/useMe";

export default function DiscoverPage() {
  const { me, error: meError } = useMe(true);
  const [candidates, setCandidates] = useState<DiscoveryCandidate[] | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [subscribed, setSubscribed] = useState<Set<string>>(new Set());

  async function discover() {
    setLoading(true);
    setError(null);
    try {
      setCandidates(await api<DiscoveryCandidate[]>("/api/discovery", { method: "POST" }));
    } catch (cause) {
      setError(cause instanceof ApiError ? cause.message : "Could not discover feeds");
    } finally {
      setLoading(false);
    }
  }

  async function subscribe(feedUrl: string) {
    setError(null);
    try {
      await api("/api/feeds", { method: "POST", body: JSON.stringify({ url: feedUrl }) });
      setSubscribed((current) => new Set(current).add(feedUrl));
    } catch (cause) {
      setError(cause instanceof ApiError ? cause.message : "Could not add feed");
    }
  }

  if (meError) return <p className="text-sm text-red-600">{meError}</p>;
  if (!me) return <p className="text-sm text-stone-500">Loading…</p>;

  return (
    <section className="space-y-6">
      <div>
        <h1 className="font-serif text-3xl font-semibold tracking-tight text-stone-900">
          Discover feeds
        </h1>
        <p className="mt-2 text-sm text-stone-600">
          Lodestar proposes feeds for your interests, then checks each one before you subscribe.
        </p>
      </div>

      <button
        type="button"
        onClick={discover}
        disabled={loading}
        className="inline-flex items-center gap-2 rounded-xl bg-brand-900 px-5 py-2.5 text-sm font-medium text-white shadow-sm transition-colors hover:bg-brand-800 disabled:opacity-50"
      >
        {loading ? (
          <>
            <span className="h-4 w-4 animate-spin rounded-full border-2 border-white/30 border-t-white" />
            Finding feeds…
          </>
        ) : (
          "Find feeds for me"
        )}
      </button>

      {error ? (
        <p className="text-sm text-red-600" role="alert">
          {error}
        </p>
      ) : null}

      {candidates && candidates.length === 0 ? (
        <div className="rounded-2xl border border-dashed border-stone-300 bg-white/50 p-10 text-center">
          <p className="text-sm text-stone-600">No new feeds found. Try again later.</p>
        </div>
      ) : null}

      {candidates && candidates.length > 0 ? (
        <ul className="divide-y divide-stone-100 rounded-2xl border border-stone-200 bg-white px-5 shadow-card">
          {candidates.map((candidate) => (
            <li key={candidate.feedUrl} className="flex items-start justify-between gap-4 py-4">
              <div className="min-w-0">
                <p className="truncate font-medium text-stone-900">{candidate.title}</p>
                <a
                  href={candidate.siteUrl ?? candidate.feedUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="mt-0.5 block truncate text-xs text-stone-500 transition-colors hover:text-brand-700 hover:underline"
                >
                  {candidate.feedUrl}
                </a>
                <p className="mt-1 text-xs text-stone-600">{candidate.reason}</p>
                {candidate.valid ? (
                  candidate.sampleTitles.length > 0 ? (
                    <ul className="mt-2 list-disc space-y-0.5 pl-5 text-xs text-stone-500">
                      {candidate.sampleTitles.map((title) => (
                        <li key={title}>{title}</li>
                      ))}
                    </ul>
                  ) : null
                ) : (
                  <p className="mt-2 inline-flex items-center gap-1.5 rounded-full bg-amber-50 px-2.5 py-1 text-xs font-medium text-amber-700 ring-1 ring-amber-200">
                    {candidate.error}
                  </p>
                )}
              </div>
              {candidate.valid ? (
                subscribed.has(candidate.feedUrl) ? (
                  <span className="inline-flex shrink-0 items-center gap-1 rounded-lg bg-emerald-50 px-3 py-1.5 text-sm font-medium text-emerald-700 ring-1 ring-emerald-200">
                    <Star className="h-3.5 w-3.5" />
                    Subscribed
                  </span>
                ) : (
                  <button
                    type="button"
                    onClick={() => void subscribe(candidate.feedUrl)}
                    className="shrink-0 rounded-lg bg-brand-900 px-4 py-1.5 text-sm font-medium text-white transition-colors hover:bg-brand-800"
                  >
                    Subscribe
                  </button>
                )
              ) : null}
            </li>
          ))}
        </ul>
      ) : null}
    </section>
  );
}
