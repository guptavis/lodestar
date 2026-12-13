"use client";

import { useEffect, useState, type FormEvent } from "react";
import { FeedRow } from "@/components/FeedRow";
import { Star } from "@/components/Logo";
import { api, ApiError, type DiscoveryCandidate, type Feed } from "@/lib/api";
import { useMe } from "@/lib/useMe";

export default function FeedsPage() {
  const { me, error: meError } = useMe();
  const [feeds, setFeeds] = useState<Feed[]>([]);
  const [url, setUrl] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [candidates, setCandidates] = useState<DiscoveryCandidate[] | null>(null);
  const [discovering, setDiscovering] = useState(false);
  const [subscribed, setSubscribed] = useState<Set<string>>(new Set());

  async function refresh() {
    try {
      setFeeds(await api<Feed[]>("/api/feeds"));
    } catch (cause) {
      setError(cause instanceof ApiError ? cause.message : "Could not load feeds");
    }
  }

  useEffect(() => {
    void refresh();
  }, []);

  async function add(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const feed = await api<Feed>("/api/feeds", {
        method: "POST",
        body: JSON.stringify({ url }),
      });
      setFeeds((current) => [...current.filter((value) => value.id !== feed.id), feed]);
      setUrl("");
    } catch (cause) {
      setError(cause instanceof ApiError ? cause.message : "Could not add feed");
    } finally {
      setBusy(false);
    }
  }

  async function remove(id: number) {
    setError(null);
    try {
      await api(`/api/feeds/${id}/subscription`, { method: "DELETE" });
      setFeeds((current) => current.filter((feed) => feed.id !== id));
    } catch (cause) {
      setError(cause instanceof ApiError ? cause.message : "Could not remove feed");
    }
  }

  async function discover() {
    setDiscovering(true);
    setError(null);
    try {
      setCandidates(await api<DiscoveryCandidate[]>("/api/discovery", { method: "POST" }));
    } catch (cause) {
      setError(cause instanceof ApiError ? cause.message : "Could not discover feeds");
    } finally {
      setDiscovering(false);
    }
  }

  async function subscribe(feedUrl: string) {
    setError(null);
    try {
      const feed = await api<Feed>("/api/feeds", {
        method: "POST",
        body: JSON.stringify({ url: feedUrl }),
      });
      setFeeds((current) => [...current.filter((value) => value.id !== feed.id), feed]);
      setSubscribed((current) => new Set(current).add(feedUrl));
    } catch (cause) {
      setError(cause instanceof ApiError ? cause.message : "Could not add feed");
    }
  }

  if (meError) return <p className="text-sm text-red-600">{meError}</p>;
  if (!me) return <p className="text-sm text-stone-500">Loading feeds…</p>;

  return (
    <section className="space-y-6">
      <div>
        <h1 className="font-serif text-3xl font-semibold tracking-tight text-stone-900">Feeds</h1>
        <p className="mt-2 text-sm text-stone-600">
          Add feeds by URL, or let Lodestar discover feeds for your interests.
        </p>
      </div>

      <form onSubmit={add} className="flex flex-col gap-2 sm:flex-row">
        <label htmlFor="feed-url" className="sr-only">
          Feed URL
        </label>
        <input
          id="feed-url"
          type="url"
          required
          value={url}
          onChange={(event) => setUrl(event.target.value)}
          placeholder="https://example.com/feed.xml"
          className="flex-1 rounded-xl border border-stone-300 bg-white px-4 py-2.5 text-sm text-stone-900 shadow-sm transition-colors hover:border-stone-400"
        />
        <button
          type="submit"
          disabled={busy}
          className="rounded-xl bg-brand-900 px-5 py-2.5 text-sm font-medium text-white shadow-sm transition-colors hover:bg-brand-800 disabled:opacity-50"
        >
          {busy ? "Adding…" : "Add feed"}
        </button>
      </form>

      <div className="rounded-2xl border border-stone-200 bg-white p-4 shadow-card">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="font-serif text-lg font-semibold text-stone-900">Discover feeds</h2>
            <p className="text-xs text-stone-600">
              Lodestar proposes feeds for your interests, then checks each one before you subscribe.
            </p>
          </div>
          <button
            type="button"
            onClick={discover}
            disabled={discovering}
            className="inline-flex items-center gap-2 rounded-xl border border-brand-300 bg-white px-4 py-2 text-sm font-medium text-brand-700 transition-colors hover:bg-brand-50 disabled:opacity-50"
          >
            {discovering ? "Finding feeds…" : "Find feeds for me"}
          </button>
        </div>

        {candidates && candidates.length === 0 ? (
          <p className="mt-3 text-sm text-stone-600">No new feeds found. Try again later.</p>
        ) : null}

        {candidates && candidates.length > 0 ? (
          <ul className="mt-3 divide-y divide-stone-100">
            {candidates.map((candidate) => (
              <li key={candidate.feedUrl} className="flex items-start justify-between gap-4 py-3">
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
                      <ul className="mt-1.5 list-disc space-y-0.5 pl-5 text-xs text-stone-500">
                        {candidate.sampleTitles.map((title) => (
                          <li key={title}>{title}</li>
                        ))}
                      </ul>
                    ) : null
                  ) : (
                    <p className="mt-1.5 inline-flex items-center gap-1.5 rounded-full bg-amber-50 px-2.5 py-1 text-xs font-medium text-amber-700 ring-1 ring-amber-200">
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
      </div>

      {error ? (
        <p className="text-sm text-red-600" role="alert">
          {error}
        </p>
      ) : null}

      {feeds.length === 0 ? (
        <div className="rounded-2xl border border-dashed border-stone-300 bg-white/50 p-10 text-center">
          <p className="text-sm text-stone-600">No feeds yet. Add or discover one above.</p>
        </div>
      ) : (
        <div>
          <h2 className="font-serif text-lg font-semibold text-stone-900">Your feeds</h2>
          <ul className="mt-2 divide-y divide-stone-100 rounded-2xl border border-stone-200 bg-white px-5 shadow-card">
            {feeds.map((feed) => (
              <FeedRow key={feed.id} feed={feed} onDelete={() => void remove(feed.id)} />
            ))}
          </ul>
        </div>
      )}
    </section>
  );
}
