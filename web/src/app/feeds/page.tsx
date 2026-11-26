"use client";

import { useEffect, useState, type FormEvent } from "react";
import { FeedRow } from "@/components/FeedRow";
import { api, ApiError, type Feed } from "@/lib/api";
import { useMe } from "@/lib/useMe";

export default function FeedsPage() {
  const { me, error: meError } = useMe();
  const [feeds, setFeeds] = useState<Feed[]>([]);
  const [url, setUrl] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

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

  if (meError) return <p className="text-sm text-red-600">{meError}</p>;
  if (!me) return <p className="text-sm text-slate-500">Loading feeds…</p>;

  return (
    <section className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold">Feeds</h1>
        <p className="mt-1 text-sm text-slate-600">
          Add RSS or Atom URLs. Feeds are validated before they are saved.
        </p>
      </div>

      <form onSubmit={add} className="flex flex-col gap-2 sm:flex-row">
        <label htmlFor="feed-url" className="sr-only">Feed URL</label>
        <input
          id="feed-url"
          type="url"
          required
          value={url}
          onChange={(event) => setUrl(event.target.value)}
          placeholder="https://example.com/feed.xml"
          className="flex-1 rounded-md border border-slate-300 bg-white p-2 text-sm"
        />
        <button
          type="submit"
          disabled={busy}
          className="rounded-md bg-slate-900 px-4 py-2 text-sm font-medium text-white disabled:opacity-50"
        >
          {busy ? "Adding…" : "Add feed"}
        </button>
      </form>

      {error ? <p className="text-sm text-red-600" role="alert">{error}</p> : null}

      {feeds.length === 0 ? (
        <p className="text-sm text-slate-600">No feeds yet. Add your first one above.</p>
      ) : (
        <ul className="divide-y divide-slate-200 rounded-lg border border-slate-200 bg-white px-4">
          {feeds.map((feed) => (
            <FeedRow key={feed.id} feed={feed} onDelete={() => void remove(feed.id)} />
          ))}
        </ul>
      )}
    </section>
  );
}
