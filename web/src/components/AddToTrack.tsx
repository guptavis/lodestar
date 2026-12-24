"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { api, ApiError, type TrackSummary } from "@/lib/api";

export function AddToTrack({ articleId }: { articleId: number }) {
  const [tracks, setTracks] = useState<TrackSummary[] | null>(null);
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [adding, setAdding] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    api<TrackSummary[]>("/api/tracks")
      .then((value) => {
        if (!active) return;
        setTracks(value);
        if (value.length > 0) setSelectedId(value[0].id);
      })
      .catch(() => {
        if (active) setTracks([]);
      });
    return () => {
      active = false;
    };
  }, []);

  async function add() {
    if (selectedId === null || adding) return;
    setAdding(true);
    setMessage(null);
    setError(null);
    try {
      await api(`/api/tracks/${selectedId}/items`, {
        method: "POST",
        body: JSON.stringify({ articleId }),
      });
      const selected = tracks?.find((track) => track.id === selectedId);
      setMessage(`Added to ${selected?.title ?? "track"}.`);
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 409) {
        setError("This article is already in that track.");
      } else {
        setError("Could not add this article to the track.");
      }
    } finally {
      setAdding(false);
    }
  }

  if (tracks === null) {
    return <div className="h-16 animate-pulse rounded-2xl border border-zinc-200 bg-white" />;
  }

  if (tracks.length === 0) {
    return (
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-dashed border-zinc-300 bg-white/70 px-5 py-4 text-sm text-zinc-600">
        <span>No tracks yet. Create one to collect articles toward a goal.</span>
        <Link
          href="/learn"
          className="font-medium text-brand-700 hover:text-brand-900 hover:underline"
        >
          Create a track
        </Link>
      </div>
    );
  }

  return (
    <div className="rounded-2xl border border-zinc-200 bg-white p-4 shadow-sm sm:p-5">
      <div className="flex flex-wrap items-end gap-3">
        <div className="min-w-[12rem] flex-1">
          <label
            htmlFor="add-to-track-select"
            className="block text-xs font-medium uppercase tracking-wider text-zinc-500"
          >
            Add to track
          </label>
          <select
            id="add-to-track-select"
            value={selectedId ?? ""}
            onChange={(event) => {
              setSelectedId(Number(event.target.value));
              setMessage(null);
              setError(null);
            }}
            className="mt-1.5 w-full rounded-xl border border-zinc-300 bg-white px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
          >
            {tracks.map((track) => (
              <option key={track.id} value={track.id}>
                {track.title}
              </option>
            ))}
          </select>
        </div>
        <button
          type="button"
          onClick={() => void add()}
          disabled={adding || selectedId === null}
          className="rounded-xl bg-brand-900 px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-brand-800 disabled:opacity-50"
        >
          {adding ? "Adding…" : "Add to track"}
        </button>
      </div>

      {message ? (
        <div
          role="status"
          className="mt-3 flex flex-wrap items-center gap-2 text-sm text-emerald-700"
        >
          <p>{message}</p>
          {selectedId !== null ? (
            <Link href={`/tracks/${selectedId}`} className="font-medium underline underline-offset-2">
              View track
            </Link>
          ) : null}
        </div>
      ) : null}
      {error ? (
        <p role="alert" className="mt-3 text-sm text-red-600">
          {error}
        </p>
      ) : null}
    </div>
  );
}
