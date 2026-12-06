"use client";

import { useState } from "react";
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
  if (!me) return <p className="text-sm text-slate-500">Loading…</p>;

  return (
    <section className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold">Discover feeds</h1>
        <p className="mt-1 text-sm text-slate-600">
          Lodestar proposes feeds for your interests, then checks each one before you subscribe.
        </p>
      </div>

      <button
        type="button"
        onClick={discover}
        disabled={loading}
        className="rounded-md bg-slate-900 px-4 py-2 text-sm font-medium text-white disabled:opacity-50"
      >
        {loading ? "Finding feeds…" : "Find feeds for me"}
      </button>

      {error ? <p className="text-sm text-red-600" role="alert">{error}</p> : null}

      {candidates && candidates.length === 0 ? (
        <p className="text-sm text-slate-600">No new feeds found. Try again later.</p>
      ) : null}

      {candidates && candidates.length > 0 ? (
        <ul className="divide-y divide-slate-200 rounded-lg border border-slate-200 bg-white px-4">
          {candidates.map((candidate) => (
            <li key={candidate.feedUrl} className="flex items-start justify-between gap-4 py-4">
              <div>
                <p className="font-medium text-slate-900">{candidate.title}</p>
                <a
                  href={candidate.siteUrl ?? candidate.feedUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="text-xs text-slate-500 hover:underline"
                >
                  {candidate.feedUrl}
                </a>
                <p className="mt-1 text-xs text-slate-600">{candidate.reason}</p>
                {candidate.valid ? (
                  candidate.sampleTitles.length > 0 ? (
                    <ul className="mt-1 list-disc pl-5 text-xs text-slate-500">
                      {candidate.sampleTitles.map((title) => (
                        <li key={title}>{title}</li>
                      ))}
                    </ul>
                  ) : null
                ) : (
                  <p className="mt-1 text-xs text-amber-700">{candidate.error}</p>
                )}
              </div>
              {candidate.valid ? (
                subscribed.has(candidate.feedUrl) ? (
                  <span className="text-sm text-slate-500">Subscribed</span>
                ) : (
                  <button
                    type="button"
                    onClick={() => void subscribe(candidate.feedUrl)}
                    className="text-sm text-slate-900 underline hover:text-slate-600"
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
