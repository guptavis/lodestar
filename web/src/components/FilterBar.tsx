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

export function FilterBar({ minScore, feedId, since, feeds, onChange }: FilterBarProps) {
  return (
    <div className="grid gap-3 rounded-lg border border-slate-200 bg-white p-4 sm:grid-cols-3">
      <label className="text-xs font-medium text-slate-600">
        Minimum relevance
        <select
          aria-label="Minimum relevance"
          value={minScore}
          onChange={(event) => onChange("minScore", event.target.value)}
          className="mt-1 w-full rounded-md border border-slate-300 bg-white p-2 text-sm text-slate-900"
        >
          {[0, 40, 60, 80].map((value) => (
            <option key={value} value={value}>{value}</option>
          ))}
        </select>
      </label>
      <label className="text-xs font-medium text-slate-600">
        Feed
        <select
          aria-label="Feed"
          value={feedId ?? ""}
          onChange={(event) => onChange("feedId", event.target.value || null)}
          className="mt-1 w-full rounded-md border border-slate-300 bg-white p-2 text-sm text-slate-900"
        >
          <option value="">All feeds</option>
          {feeds.map((feed) => (
            <option key={feed.id} value={feed.id}>{feed.title ?? feed.feedUrl}</option>
          ))}
        </select>
      </label>
      <label className="text-xs font-medium text-slate-600">
        Date window
        <select
          aria-label="Date window"
          value={sinceOption(since)}
          onChange={(event) => {
            const value = event.target.value;
            onChange("since", value
              ? new Date(Date.now() - Number(value) * 3_600_000).toISOString()
              : null);
          }}
          className="mt-1 w-full rounded-md border border-slate-300 bg-white p-2 text-sm text-slate-900"
        >
          <option value="">Any time</option>
          <option value="24">Past 24 hours</option>
          <option value="168">Past 7 days</option>
          <option value="720">Past 30 days</option>
        </select>
      </label>
    </div>
  );
}
