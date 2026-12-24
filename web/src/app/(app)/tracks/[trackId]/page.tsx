"use client";

import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useCallback, useEffect, useState } from "react";
import {
  api,
  ApiError,
  type TrackDetail,
  type TrackItem,
  type TrackSuggestion,
} from "@/lib/api";
import { useMe } from "@/lib/useMe";

function formatDate(value: string): string {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "";
  return date.toLocaleDateString(undefined, { month: "short", day: "numeric" });
}

export default function TrackDetailPage() {
  const params = useParams<{ trackId: string }>();
  const router = useRouter();
  const { me, error: meError } = useMe(true);
  const trackId = Number(params.trackId);

  const [track, setTrack] = useState<TrackDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const [editing, setEditing] = useState(false);
  const [editTitle, setEditTitle] = useState("");
  const [editGoal, setEditGoal] = useState("");
  const [savingEdit, setSavingEdit] = useState(false);

  const [confirmDelete, setConfirmDelete] = useState(false);
  const [deleting, setDeleting] = useState(false);

  const [updatingItemId, setUpdatingItemId] = useState<number | null>(null);
  const [suggestions, setSuggestions] = useState<TrackSuggestion[] | null>(null);
  const [suggestionsLoading, setSuggestionsLoading] = useState(false);
  const [suggestionError, setSuggestionError] = useState<string | null>(null);
  const [addingSuggestion, setAddingSuggestion] = useState<number | null>(null);

  const loadTrack = useCallback(async () => {
    if (!Number.isFinite(trackId) || trackId <= 0) {
      setError("Track not found");
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const value = await api<TrackDetail>(`/api/tracks/${trackId}`);
      setTrack(value);
      setEditTitle(value.title);
      setEditGoal(value.goal ?? "");
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) return;
      setError(
        cause instanceof ApiError && cause.status === 404
          ? "Track not found"
          : "Could not load this track.",
      );
    } finally {
      setLoading(false);
    }
  }, [trackId]);

  useEffect(() => {
    void loadTrack();
  }, [loadTrack]);

  async function toggleItem(item: TrackItem) {
    if (!track || updatingItemId !== null) return;
    setUpdatingItemId(item.id);
    setActionError(null);
    try {
      const updated = await api<TrackItem>(
        `/api/tracks/${track.id}/items/${item.id}`,
        {
          method: "PATCH",
          body: JSON.stringify({ completed: item.completedAt === null }),
        },
      );
      setTrack((current) =>
        current
          ? {
              ...current,
              items: current.items.map((existing) =>
                existing.id === updated.id ? updated : existing,
              ),
            }
          : current,
      );
    } catch {
      setActionError("Could not update that article.");
    } finally {
      setUpdatingItemId(null);
    }
  }

  async function removeItem(item: TrackItem) {
    if (!track) return;
    setActionError(null);
    try {
      await api<void>(`/api/tracks/${track.id}/items/${item.id}`, {
        method: "DELETE",
      });
      setTrack((current) =>
        current
          ? { ...current, items: current.items.filter((existing) => existing.id !== item.id) }
          : current,
      );
    } catch {
      setActionError("Could not remove that article.");
    }
  }

  async function saveEdit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!track || savingEdit || !editTitle.trim()) return;
    setSavingEdit(true);
    setActionError(null);
    try {
      const updated = await api<TrackDetail>(`/api/tracks/${track.id}`, {
        method: "PUT",
        body: JSON.stringify({
          title: editTitle.trim(),
          goal: editGoal.trim() || null,
        }),
      });
      setTrack(updated);
      setEditing(false);
    } catch {
      setActionError("Could not save the track.");
    } finally {
      setSavingEdit(false);
    }
  }

  async function deleteTrack() {
    if (!track || deleting) return;
    setDeleting(true);
    setActionError(null);
    try {
      await api<void>(`/api/tracks/${track.id}`, { method: "DELETE" });
      router.push("/learn");
    } catch {
      setActionError("Could not delete the track.");
      setDeleting(false);
    }
  }

  async function fetchSuggestions() {
    if (!track || suggestionsLoading) return;
    setSuggestionsLoading(true);
    setSuggestionError(null);
    setSuggestions(null);
    try {
      const value = await api<TrackSuggestion[]>(
        `/api/tracks/${track.id}/suggestions`,
        { method: "POST" },
      );
      setSuggestions(value);
    } catch {
      setSuggestionError("Could not suggest articles right now.");
    } finally {
      setSuggestionsLoading(false);
    }
  }

  async function addSuggestion(suggestion: TrackSuggestion) {
    if (!track || addingSuggestion !== null) return;
    setAddingSuggestion(suggestion.articleId);
    setSuggestionError(null);
    try {
      const item = await api<TrackItem>(`/api/tracks/${track.id}/items`, {
        method: "POST",
        body: JSON.stringify({ articleId: suggestion.articleId }),
      });
      setTrack((current) =>
        current ? { ...current, items: [...current.items, item] } : current,
      );
      setSuggestions((current) =>
        current
          ? current.filter((value) => value.articleId !== suggestion.articleId)
          : current,
      );
    } catch (cause) {
      setSuggestionError(
        cause instanceof ApiError && cause.status === 409
          ? "That article is already in this track."
          : "Could not add that article.",
      );
    } finally {
      setAddingSuggestion(null);
    }
  }

  if (meError) return <p className="text-sm text-red-600">{meError}</p>;
  if (!me) return <p className="text-sm text-zinc-500">Loading track…</p>;

  if (loading) {
    return (
      <section className="mx-auto max-w-4xl space-y-4">
        <div className="h-4 w-28 animate-pulse rounded bg-zinc-200" />
        <div className="h-40 animate-pulse rounded-2xl border border-zinc-200 bg-white" />
        <div className="h-28 animate-pulse rounded-2xl border border-zinc-200 bg-white" />
      </section>
    );
  }

  if (error || !track) {
    return (
      <div className="mx-auto max-w-2xl rounded-2xl border border-zinc-200 bg-white p-8 text-center">
        <p className="text-sm text-zinc-600">{error ?? "Track not found"}</p>
        <Link
          href="/learn"
          className="mt-4 inline-block text-sm font-medium text-brand-700 hover:underline"
        >
          Back to Learn
        </Link>
      </div>
    );
  }

  const completedCount = track.items.filter((item) => item.completedAt !== null).length;
  const progress =
    track.items.length === 0 ? 0 : Math.round((completedCount / track.items.length) * 100);

  return (
    <section className="mx-auto max-w-4xl space-y-7">
      <Link
        href="/learn"
        className="inline-flex items-center gap-1 text-sm text-zinc-500 transition-colors hover:text-brand-800"
      >
        ← Back to Learn
      </Link>

      <header className="rounded-2xl border border-zinc-200 bg-white p-6 shadow-sm sm:p-8">
        <div className="flex flex-col justify-between gap-5 sm:flex-row sm:items-start">
          <div className="min-w-0">
            <p className="font-mono text-[11px] uppercase tracking-widest text-gold-600">
              Learning track
            </p>
            <h1 className="mt-1.5 text-3xl font-semibold tracking-tight text-zinc-900">
              {track.title}
            </h1>
            {track.goal ? (
              <p className="mt-2 max-w-xl text-sm leading-6 text-zinc-600">{track.goal}</p>
            ) : null}
          </div>
          <div className="flex shrink-0 flex-wrap gap-2">
            <button
              type="button"
              onClick={() => {
                setEditTitle(track.title);
                setEditGoal(track.goal ?? "");
                setEditing((value) => !value);
                setConfirmDelete(false);
              }}
              className="rounded-lg border border-zinc-300 bg-white px-3.5 py-2 text-sm font-medium text-zinc-700 transition-colors hover:border-brand-300 hover:text-brand-800"
            >
              Edit track
            </button>
            <button
              type="button"
              onClick={() => setConfirmDelete((value) => !value)}
              className="rounded-lg border border-zinc-300 bg-white px-3.5 py-2 text-sm font-medium text-zinc-700 transition-colors hover:border-red-300 hover:text-red-700"
            >
              Delete track
            </button>
          </div>
        </div>

        <div className="mt-5">
          <div className="flex items-center justify-between text-xs text-zinc-500">
            <span>
              {completedCount} of {track.items.length} complete
            </span>
            <span className="font-mono text-[11px] text-zinc-400">{progress}%</span>
          </div>
          <div className="mt-1.5 h-1.5 overflow-hidden rounded-full bg-zinc-100">
            <div
              className="h-full rounded-full bg-brand-900 transition-[width]"
              style={{ width: `${progress}%` }}
            />
          </div>
        </div>

        {editing ? (
          <form
            onSubmit={(event) => void saveEdit(event)}
            aria-label="Edit track"
            className="mt-5 space-y-4 border-t border-zinc-100 pt-5"
          >
            <div>
              <label htmlFor="edit-track-title" className="block text-sm font-medium text-zinc-700">
                Track title
              </label>
              <input
                id="edit-track-title"
                value={editTitle}
                onChange={(event) => setEditTitle(event.target.value)}
                required
                maxLength={120}
                className="mt-1.5 w-full rounded-xl border border-zinc-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
              />
            </div>
            <div>
              <label htmlFor="edit-track-goal" className="block text-sm font-medium text-zinc-700">
                Goal (optional)
              </label>
              <textarea
                id="edit-track-goal"
                value={editGoal}
                onChange={(event) => setEditGoal(event.target.value)}
                rows={2}
                maxLength={500}
                className="mt-1.5 w-full resize-y rounded-xl border border-zinc-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
              />
            </div>
            <div className="flex gap-2">
              <button
                type="submit"
                disabled={savingEdit || !editTitle.trim()}
                className="rounded-lg bg-brand-900 px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-brand-800 disabled:opacity-50"
              >
                {savingEdit ? "Saving…" : "Save changes"}
              </button>
              <button
                type="button"
                onClick={() => setEditing(false)}
                className="rounded-lg border border-zinc-300 bg-white px-4 py-2 text-sm font-medium text-zinc-700 transition-colors hover:border-brand-300"
              >
                Cancel
              </button>
            </div>
          </form>
        ) : null}

        {confirmDelete ? (
          <div
            role="alertdialog"
            aria-label="Delete track confirmation"
            className="mt-5 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
          >
            <p>Delete this track and its article list? This cannot be undone.</p>
            <div className="flex gap-2">
              <button
                type="button"
                onClick={() => void deleteTrack()}
                disabled={deleting}
                className="rounded-lg bg-red-700 px-3.5 py-1.5 text-xs font-semibold text-white transition-colors hover:bg-red-800 disabled:opacity-50"
              >
                {deleting ? "Deleting…" : "Delete permanently"}
              </button>
              <button
                type="button"
                onClick={() => setConfirmDelete(false)}
                className="rounded-lg border border-red-200 bg-white px-3.5 py-1.5 text-xs font-medium text-red-800"
              >
                Cancel
              </button>
            </div>
          </div>
        ) : null}
      </header>

      {actionError ? (
        <p role="alert" className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">
          {actionError}
        </p>
      ) : null}

      <section aria-labelledby="track-items-heading" className="space-y-3">
        <div>
          <h2 id="track-items-heading" className="text-xl font-semibold tracking-tight text-zinc-900">
            Articles
          </h2>
          <p className="mt-1 text-sm text-zinc-500">
            Completing all three recall questions on an article marks it complete here.
          </p>
        </div>

        {track.items.length === 0 ? (
          <div className="rounded-2xl border border-dashed border-zinc-300 bg-white/70 p-8 text-center text-sm text-zinc-600">
            No articles in this track yet. Add one from an article page or ask for
            suggestions below.
          </div>
        ) : (
          <ul className="space-y-2.5">
            {track.items.map((item) => (
              <li
                key={item.id}
                className="rounded-xl border border-zinc-200 bg-white p-4 shadow-sm sm:p-5"
              >
                <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-start">
                  <div className="flex min-w-0 items-start gap-3">
                    <input
                      type="checkbox"
                      checked={item.completedAt !== null}
                      onChange={() => void toggleItem(item)}
                      disabled={updatingItemId === item.id}
                      aria-label={
                        item.completedAt === null
                          ? `Mark ${item.title} complete`
                          : `Mark ${item.title} incomplete`
                      }
                      className="mt-1 h-4 w-4 shrink-0 accent-brand-900"
                    />
                    <div className="min-w-0">
                      <h3
                        className={`text-base font-semibold leading-snug tracking-tight ${
                          item.completedAt !== null ? "text-zinc-400 line-through" : "text-zinc-900"
                        }`}
                      >
                        {item.title}
                      </h3>
                      <p className="mt-1 font-mono text-[11px] uppercase tracking-wider text-zinc-400">
                        {item.source ?? "Saved article"}
                        {item.completedAt ? (
                          <>
                            <span className="mx-1 text-zinc-300">·</span>
                            Completed {formatDate(item.completedAt)}
                          </>
                        ) : null}
                      </p>
                    </div>
                  </div>

                  <div className="flex shrink-0 items-center gap-3">
                    {item.articleId !== null ? (
                      <Link
                        href={`/articles/${item.articleId}`}
                        className="text-sm font-medium text-brand-700 hover:text-brand-900 hover:underline"
                      >
                        Study article
                      </Link>
                    ) : (
                      <span className="text-xs text-zinc-400">Article unavailable</span>
                    )}
                    <button
                      type="button"
                      onClick={() => void removeItem(item)}
                      aria-label={`Remove ${item.title}`}
                      className="rounded-lg border border-zinc-300 bg-white px-3 py-1.5 text-xs font-medium text-zinc-600 transition-colors hover:border-red-300 hover:text-red-700"
                    >
                      Remove
                    </button>
                  </div>
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>

      <section
        aria-labelledby="track-suggestions-heading"
        className="space-y-3 rounded-2xl border border-zinc-200 bg-white p-5 shadow-sm sm:p-6"
      >
        <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
          <div>
            <h2
              id="track-suggestions-heading"
              className="text-xl font-semibold tracking-tight text-zinc-900"
            >
              Suggested next
            </h2>
            <p className="mt-1 text-sm text-zinc-500">
              Picked only from articles already ranked in your stream.
            </p>
          </div>
          <button
            type="button"
            onClick={() => void fetchSuggestions()}
            disabled={suggestionsLoading}
            className="shrink-0 rounded-xl bg-brand-900 px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-brand-800 disabled:opacity-50"
          >
            {suggestionsLoading ? "Finding suggestions…" : "Suggest articles"}
          </button>
        </div>

        {suggestionError ? (
          <p role="alert" className="rounded-xl border border-red-200 bg-red-50 p-3 text-sm text-red-700">
            {suggestionError}
          </p>
        ) : null}

        {suggestions === null ? (
          <p className="text-sm text-zinc-500">
            Ask for a few candidates when you want a hand choosing the next article.
          </p>
        ) : suggestions.length === 0 ? (
          <p className="text-sm text-zinc-500">
            No suggestions from your stream right now.
          </p>
        ) : (
          <div className="space-y-3">
            {suggestions.map((suggestion) => (
              <article
                key={suggestion.articleId}
                className="rounded-xl border border-zinc-200 bg-[#faf8f4] p-4"
              >
                <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-start">
                  <div className="min-w-0">
                    <h3 className="text-base font-semibold leading-snug tracking-tight text-zinc-900">
                      {suggestion.title}
                    </h3>
                    <p className="mt-1 font-mono text-[11px] uppercase tracking-wider text-zinc-400">
                      {suggestion.source ?? "Ranked article"}
                      <span className="mx-1 text-zinc-300">·</span>
                      Relevance {suggestion.relevance}
                    </p>
                    {suggestion.summary ? (
                      <p className="mt-2 text-sm leading-6 text-zinc-600">{suggestion.summary}</p>
                    ) : null}
                    <p className="mt-2 text-sm italic leading-6 text-zinc-700">{suggestion.reason}</p>
                  </div>
                  <button
                    type="button"
                    onClick={() => void addSuggestion(suggestion)}
                    disabled={addingSuggestion !== null}
                    aria-label={`Add ${suggestion.title} to track`}
                    className="shrink-0 rounded-lg border border-brand-300 bg-white px-3.5 py-2 text-xs font-semibold text-brand-800 transition-colors hover:bg-brand-50 disabled:opacity-50"
                  >
                    {addingSuggestion === suggestion.articleId ? "Adding…" : "Add to track"}
                  </button>
                </div>
              </article>
            ))}
          </div>
        )}
      </section>
    </section>
  );
}
