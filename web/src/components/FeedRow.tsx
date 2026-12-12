import type { Feed } from "@/lib/api";

export function FeedRow({ feed, onDelete }: { feed: Feed; onDelete: () => void }) {
  return (
    <li className="flex items-start justify-between gap-4 py-4">
      <div className="min-w-0">
        <p className="truncate font-medium text-stone-900">{feed.title ?? feed.feedUrl}</p>
        <a
          href={feed.siteUrl ?? feed.feedUrl}
          target="_blank"
          rel="noreferrer"
          className="mt-0.5 block truncate text-xs text-stone-500 transition-colors hover:text-brand-700 hover:underline"
        >
          {feed.feedUrl}
        </a>
        <p className="mt-1 text-xs text-stone-500">
          {feed.lastPolledAt
            ? `Last polled ${new Date(feed.lastPolledAt).toLocaleString()}`
            : "Not polled yet"}
        </p>
        {feed.consecutiveFailures > 0 ? (
          <p className="mt-1 text-xs text-amber-700">
            {feed.lastError ?? `${feed.consecutiveFailures} consecutive failures`}
          </p>
        ) : null}
      </div>
      <div className="flex shrink-0 items-center gap-3">
        {feed.failing ? (
          <span className="rounded-full bg-amber-50 px-2.5 py-1 text-xs font-semibold text-amber-700 ring-1 ring-amber-200">
            Failing
          </span>
        ) : (
          <span className="rounded-full bg-emerald-50 px-2.5 py-1 text-xs font-semibold text-emerald-700 ring-1 ring-emerald-200">
            Active
          </span>
        )}
        <button
          type="button"
          onClick={onDelete}
          className="rounded-lg px-2.5 py-1.5 text-sm font-medium text-stone-500 transition-colors hover:bg-red-50 hover:text-red-600"
        >
          Remove
        </button>
      </div>
    </li>
  );
}
