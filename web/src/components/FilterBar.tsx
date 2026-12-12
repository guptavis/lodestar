"use client";

import type { Feed } from "@/lib/api";

type FilterBarProps = {
  minScore: number;
  feedId: number | null;
  since: string | null;
  feeds: Feed[];
  onChange: (key: string, value: string | null) => void;
};

function sinceOption(since: string | null): string {
  if (!since) return "";
  const hours = (Date.now() - new Date(since).getTime()) / 3_600_000;
  if (hours < 36) return "24";
  if (hours < 240) return "168";
  return "720";
}

const SCORE_OPTIONS = [
  { value: "0", label: "Any" },
  { value: "40", label: "40+" },
  { value: "60", label: "60+" },
  { value: "80", label: "80+" },
];

const DATE_OPTIONS = [
  { value: "", label: "Any time" },
  { value: "24", label: "24h" },
  { value: "168", label: "7d" },
  { value: "720", label: "30d" },
];

const buttonClass = "rounded-md px-3 py-1 text-sm font-medium transition-colors";
const activeButtonClass = "bg-white text-stone-900 shadow-sm";
const idleButtonClass = "text-stone-600 hover:text-stone-900";

export function FilterBar({ minScore, feedId, since, feeds, onChange }: FilterBarProps) {
  return (
    <div className="space-y-3 rounded-2xl border border-stone-200 bg-white p-4 shadow-card">
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
        <span className="text-xs font-semibold uppercase tracking-wide text-stone-500">
          Relevance
        </span>
        <div className="inline-flex rounded-lg bg-stone-100 p-1" role="group" aria-label="Minimum relevance">
          {SCORE_OPTIONS.map((option) => {
            const active = String(minScore) === option.value;
            return (
              <button
                key={option.value}
                type="button"
                aria-pressed={active}
                onClick={() => onChange("minScore", option.value)}
                className={`${buttonClass} ${active ? activeButtonClass : idleButtonClass}`}
              >
                {option.label}
              </button>
            );
          })}
        </div>

        <span className="text-xs font-semibold uppercase tracking-wide text-stone-500">
          Date
        </span>
        <div className="inline-flex rounded-lg bg-stone-100 p-1" role="group" aria-label="Date window">
          {DATE_OPTIONS.map((option) => {
            const active = sinceOption(since) === option.value;
            return (
              <button
                key={option.value || "any"}
                type="button"
                aria-pressed={active}
                onClick={() =>
                  onChange(
                    "since",
                    option.value
                      ? new Date(Date.now() - Number(option.value) * 3_600_000).toISOString()
                      : null,
                  )
                }
                className={`${buttonClass} ${active ? activeButtonClass : idleButtonClass}`}
              >
                {option.label}
              </button>
            );
          })}
        </div>
      </div>

      <div className="flex items-center gap-3 border-t border-stone-100 pt-3">
        <span className="text-xs font-semibold uppercase tracking-wide text-stone-500">Feed</span>
        <select
          aria-label="Feed"
          value={feedId ?? ""}
          onChange={(event) => onChange("feedId", event.target.value || null)}
          className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-sm text-stone-900 shadow-sm transition-colors hover:border-stone-400"
        >
          <option value="">All feeds</option>
          {feeds.map((feed) => (
            <option key={feed.id} value={feed.id}>
              {feed.title ?? feed.feedUrl}
            </option>
          ))}
        </select>
      </div>
    </div>
  );
}
