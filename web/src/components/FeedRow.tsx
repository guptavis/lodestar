import type { Feed } from "@/lib/api";

export function FeedRow({ feed, onDelete }: { feed: Feed; onDelete: () => void }) {
  return (
    <li className="flex items-start justify-between gap-4 py-4">
      <div>
        <p className="font-medium text-slate-900">{feed.title ?? feed.feedUrl}</p>
        <a
          href={feed.siteUrl ?? feed.feedUrl}
          target="_blank"
          rel="noreferrer"
          className="text-xs text-slate-500 hover:underline"
        >
          {feed.feedUrl}
        </a>
        <p className="mt-1 text-xs text-slate-500">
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
      <div className="flex items-center gap-2">
        {feed.failing ? (
          <span className="rounded-full bg-amber-100 px-2 py-1 text-xs font-medium text-amber-800">
            Failing
          </span>
        ) : null}
        <button
          type="button"
          onClick={onDelete}
          className="text-sm text-slate-500 hover:text-red-600"
        >
          Remove
        </button>
      </div>
    </li>
  );
}
