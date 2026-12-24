"use client";

import { useEffect, useState, type FormEvent } from "react";
import {
  api,
  ApiError,
  type MemoryCategory,
  type MemoryItem,
  type MemorySettings,
  type MemorySource,
  type MemoryView,
} from "@/lib/api";

const CATEGORY_LABELS: Record<MemoryCategory, string> = {
  preference: "Preference",
  goal: "Goal",
  constraint: "Constraint",
  learning: "Learning",
};

const SOURCE_LABELS: Record<MemorySource, string> = {
  manual: "Added by you",
  feedback: "From likes and dislikes",
  reading: "From reading",
  chat: "From discussions",
  review: "From recall",
  synthesis: "From weekly reflection",
};

const CATEGORY_OPTIONS: MemoryCategory[] = ["preference", "goal", "constraint", "learning"];

function Toggle({
  label,
  checked,
  onChange,
}: {
  label: string;
  checked: boolean;
  onChange: (checked: boolean) => void;
}) {
  return (
    <label className="flex items-start gap-3 text-sm text-zinc-700">
      <input
        type="checkbox"
        checked={checked}
        onChange={(event) => onChange(event.target.checked)}
        className="mt-0.5 h-4 w-4 rounded border-zinc-300 text-brand-900 focus:ring-brand-500"
      />
      <span>{label}</span>
    </label>
  );
}

function errorMessage(cause: unknown, fallback: string): string {
  return cause instanceof ApiError ? cause.message : fallback;
}

export function MemorySettingsPanel() {
  const [view, setView] = useState<MemoryView | null>(null);
  const [draft, setDraft] = useState<MemorySettings | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [savingSettings, setSavingSettings] = useState(false);
  const [settingsStatus, setSettingsStatus] = useState<string | null>(null);
  const [settingsError, setSettingsError] = useState<string | null>(null);
  const [category, setCategory] = useState<MemoryCategory>("preference");
  const [newContent, setNewContent] = useState("");
  const [adding, setAdding] = useState(false);
  const [itemError, setItemError] = useState<string | null>(null);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [editCategory, setEditCategory] = useState<MemoryCategory>("preference");
  const [editContent, setEditContent] = useState("");
  const [confirmClear, setConfirmClear] = useState(false);
  const [clearing, setClearing] = useState(false);

  useEffect(() => {
    let active = true;
    api<MemoryView>("/api/memory")
      .then((value) => {
        if (!active) return;
        setView(value);
        setDraft(value.settings);
      })
      .catch((cause) => {
        if (active) setLoadError(errorMessage(cause, "Could not load memory"));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  function updateSetting(key: keyof MemorySettings, checked: boolean) {
    setDraft((current) => current ? { ...current, [key]: checked } : current);
    setSettingsStatus(null);
    setSettingsError(null);
  }

  async function saveSettings(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!draft) return;
    setSavingSettings(true);
    setSettingsStatus(null);
    setSettingsError(null);
    try {
      const saved = await api<MemorySettings>("/api/memory/settings", {
        method: "PUT",
        body: JSON.stringify(draft),
      });
      setDraft(saved);
      setView((current) => current ? { ...current, settings: saved } : current);
      setSettingsStatus("Memory settings saved.");
    } catch (cause) {
      setSettingsError(errorMessage(cause, "Could not save memory settings"));
    } finally {
      setSavingSettings(false);
    }
  }

  async function addItem(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!newContent.trim()) return;
    setAdding(true);
    setItemError(null);
    try {
      const item = await api<MemoryItem>("/api/memory/items", {
        method: "POST",
        body: JSON.stringify({ category, content: newContent }),
      });
      setView((current) => current ? { ...current, items: [...current.items, item] } : current);
      setNewContent("");
    } catch (cause) {
      setItemError(errorMessage(cause, "Could not add memory"));
    } finally {
      setAdding(false);
    }
  }

  function startEdit(item: MemoryItem) {
    setEditingId(item.id);
    setEditCategory(item.category);
    setEditContent(item.content);
    setItemError(null);
  }

  async function saveEdit(itemId: number) {
    if (!editContent.trim()) return;
    setItemError(null);
    try {
      const updated = await api<MemoryItem>(`/api/memory/items/${itemId}`, {
        method: "PATCH",
        body: JSON.stringify({ category: editCategory, content: editContent }),
      });
      setView((current) => current
        ? {
            ...current,
            items: current.items.map((item) => item.id === itemId ? updated : item),
          }
        : current);
      setEditingId(null);
    } catch (cause) {
      setItemError(errorMessage(cause, "Could not update memory"));
    }
  }

  async function deleteItem(itemId: number) {
    setItemError(null);
    try {
      await api(`/api/memory/items/${itemId}`, { method: "DELETE" });
      setView((current) => current
        ? { ...current, items: current.items.filter((item) => item.id !== itemId) }
        : current);
      if (editingId === itemId) setEditingId(null);
    } catch (cause) {
      setItemError(errorMessage(cause, "Could not delete memory"));
    }
  }

  async function clearAll() {
    setClearing(true);
    setItemError(null);
    try {
      await api("/api/memory/items", { method: "DELETE" });
      setView((current) => current ? { ...current, items: [] } : current);
      setConfirmClear(false);
    } catch (cause) {
      setItemError(errorMessage(cause, "Could not clear memories"));
    } finally {
      setClearing(false);
    }
  }

  if (loading) {
    return (
      <section className="rounded-lg border border-zinc-200 bg-white p-6">
        <h2 className="text-lg font-semibold text-zinc-900">Memory</h2>
        <p className="mt-2 text-sm text-zinc-500">Loading memory…</p>
      </section>
    );
  }

  if (loadError || !view || !draft) {
    return (
      <section className="rounded-lg border border-zinc-200 bg-white p-6">
        <h2 className="text-lg font-semibold text-zinc-900">Memory</h2>
        <p className="mt-2 text-sm text-red-600">{loadError ?? "Could not load memory"}</p>
      </section>
    );
  }

  return (
    <section className="space-y-6 rounded-lg border border-zinc-200 bg-white p-6">
      <div>
        <h2 className="text-lg font-semibold text-zinc-900">Memory</h2>
        <p className="mt-1 text-xs text-zinc-500">
          Lodestar learns durable preferences, goals, and constraints from your activity.
          You can review, edit, or remove anything it remembers.
        </p>
      </div>

      <form onSubmit={saveSettings} className="space-y-4">
        <div className="grid gap-3 sm:grid-cols-2">
          <Toggle
            label="Use memory"
            checked={draft.enabled}
            onChange={(checked) => updateSetting("enabled", checked)}
          />
          <Toggle
            label="Weekly reflection"
            checked={draft.weeklyReflection}
            onChange={(checked) => updateSetting("weeklyReflection", checked)}
          />
          <Toggle
            label="Learn from likes and dislikes"
            checked={draft.learnFromFeedback}
            onChange={(checked) => updateSetting("learnFromFeedback", checked)}
          />
          <Toggle
            label="Learn from reading"
            checked={draft.learnFromReading}
            onChange={(checked) => updateSetting("learnFromReading", checked)}
          />
          <Toggle
            label="Learn from discussions"
            checked={draft.learnFromChat}
            onChange={(checked) => updateSetting("learnFromChat", checked)}
          />
          <Toggle
            label="Learn from recall"
            checked={draft.learnFromReview}
            onChange={(checked) => updateSetting("learnFromReview", checked)}
          />
        </div>

        {!draft.enabled ? (
          <p className="rounded-lg bg-amber-50 px-3 py-2 text-xs text-amber-800 ring-1 ring-amber-200">
            Memory is off. Existing memories are kept for you to manage, but they are not used or updated.
          </p>
        ) : null}

        {settingsStatus ? (
          <p className="rounded-lg bg-emerald-50 px-3 py-2 text-sm text-emerald-700 ring-1 ring-emerald-200">
            {settingsStatus}
          </p>
        ) : null}
        {settingsError ? <p className="text-sm text-red-600">{settingsError}</p> : null}

        <button
          type="submit"
          disabled={savingSettings}
          className="rounded-lg bg-brand-900 px-5 py-2.5 text-sm font-medium text-white shadow-sm transition-colors hover:bg-brand-800 disabled:opacity-50"
        >
          {savingSettings ? "Saving…" : "Save memory settings"}
        </button>
      </form>

      <div className="border-t border-zinc-100 pt-5">
        <div className="flex items-center justify-between gap-3">
          <h3 className="text-sm font-semibold text-zinc-900">Saved memories</h3>
          {view.items.length > 0 ? (
            confirmClear ? (
              <span className="flex items-center gap-2 text-xs">
                <button
                  type="button"
                  onClick={() => void clearAll()}
                  disabled={clearing}
                  className="rounded-md bg-red-600 px-2.5 py-1.5 font-medium text-white disabled:opacity-50"
                >
                  {clearing ? "Clearing…" : "Confirm clear"}
                </button>
                <button
                  type="button"
                  onClick={() => setConfirmClear(false)}
                  className="rounded-md border border-zinc-300 px-2.5 py-1.5 text-zinc-600"
                >
                  Cancel
                </button>
              </span>
            ) : (
              <button
                type="button"
                onClick={() => setConfirmClear(true)}
                className="text-xs font-medium text-red-700 hover:underline"
              >
                Clear all memory
              </button>
            )
          ) : null}
        </div>

        <form onSubmit={addItem} className="mt-3 grid gap-2 sm:grid-cols-[9rem_1fr_auto]">
          <div>
            <label htmlFor="memory-category" className="sr-only">
              Memory category
            </label>
            <select
              id="memory-category"
              value={category}
              onChange={(event) => setCategory(event.target.value as MemoryCategory)}
              className="w-full rounded-lg border border-zinc-300 bg-white px-3 py-2 text-sm text-zinc-900 shadow-sm"
            >
              {CATEGORY_OPTIONS.map((option) => (
                <option key={option} value={option}>
                  {CATEGORY_LABELS[option]}
                </option>
              ))}
            </select>
          </div>
          <div>
            <label htmlFor="new-memory" className="sr-only">
              New memory
            </label>
            <input
              id="new-memory"
              value={newContent}
              maxLength={500}
              onChange={(event) => setNewContent(event.target.value)}
              placeholder="Add something Lodestar should remember…"
              className="w-full rounded-lg border border-zinc-300 bg-white px-3 py-2 text-sm text-zinc-900 shadow-sm focus:border-brand-500 focus:outline-none"
            />
          </div>
          <button
            type="submit"
            disabled={adding || !newContent.trim()}
            className="rounded-lg border border-brand-300 bg-white px-4 py-2 text-sm font-medium text-brand-700 transition-colors hover:bg-brand-50 disabled:opacity-50"
          >
            {adding ? "Adding…" : "Add memory"}
          </button>
        </form>

        {itemError ? <p className="mt-3 text-sm text-red-600">{itemError}</p> : null}

        {view.items.length === 0 ? (
          <p className="mt-4 rounded-lg border border-dashed border-zinc-300 bg-zinc-50 px-4 py-6 text-center text-sm text-zinc-500">
            No memories yet. Like or dislike articles, read, discuss, or add one above.
          </p>
        ) : (
          <ul className="mt-3 divide-y divide-zinc-100">
            {view.items.map((item) => (
              <li key={item.id} className="py-3">
                {editingId === item.id ? (
                  <div className="space-y-2">
                    <select
                      aria-label="Edit category"
                      value={editCategory}
                      onChange={(event) => setEditCategory(event.target.value as MemoryCategory)}
                      className="rounded-lg border border-zinc-300 bg-white px-3 py-1.5 text-sm text-zinc-900"
                    >
                      {CATEGORY_OPTIONS.map((option) => (
                        <option key={option} value={option}>
                          {CATEGORY_LABELS[option]}
                        </option>
                      ))}
                    </select>
                    <textarea
                      aria-label="Edit memory"
                      value={editContent}
                      maxLength={500}
                      rows={2}
                      onChange={(event) => setEditContent(event.target.value)}
                      className="w-full rounded-lg border border-zinc-300 bg-white p-2 text-sm text-zinc-900"
                    />
                    <div className="flex gap-2">
                      <button
                        type="button"
                        onClick={() => void saveEdit(item.id)}
                        className="rounded-lg bg-brand-900 px-3 py-1.5 text-xs font-medium text-white"
                      >
                        Save memory
                      </button>
                      <button
                        type="button"
                        onClick={() => setEditingId(null)}
                        className="rounded-lg border border-zinc-300 px-3 py-1.5 text-xs text-zinc-600"
                      >
                        Cancel
                      </button>
                    </div>
                  </div>
                ) : (
                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="rounded-full bg-brand-50 px-2 py-0.5 text-[11px] font-medium text-brand-800 ring-1 ring-brand-200">
                          {CATEGORY_LABELS[item.category]}
                        </span>
                        <span className="text-[11px] text-zinc-400">
                          {SOURCE_LABELS[item.source]}
                        </span>
                      </div>
                      <p className="mt-1 text-sm text-zinc-800">{item.content}</p>
                    </div>
                    <div className="flex shrink-0 items-center gap-2 text-xs">
                      <button
                        type="button"
                        aria-label={`Edit memory: ${item.content}`}
                        onClick={() => startEdit(item)}
                        className="text-zinc-500 hover:text-zinc-900"
                      >
                        Edit
                      </button>
                      <button
                        type="button"
                        aria-label={`Delete memory: ${item.content}`}
                        onClick={() => void deleteItem(item.id)}
                        className="text-red-600 hover:text-red-800"
                      >
                        Delete
                      </button>
                    </div>
                  </div>
                )}
              </li>
            ))}
          </ul>
        )}
      </div>
    </section>
  );
}
