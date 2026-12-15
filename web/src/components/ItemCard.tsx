import type { ScoredItem } from "@/lib/api";
import { CardActions } from "@/components/CardActions";

export function ItemCard({
  item,
  onFeedback,
  onSummarize,
}: {
  item: ScoredItem;
  onFeedback: (action: "like" | "none" | "hide" | "dislike") => void;
  onSummarize: () => void;
}) {
  const date = new Date(item.publishedAt).toLocaleDateString(undefined, {
    month: "short",
    day: "numeric",
    year: "numeric",
  });
  const liked = item.feedback === "like";

  return (
    <article className="group rounded-lg border border-zinc-200 bg-white px-4 py-3.5">
      <div className="flex items-start justify-between gap-3">
        <h2 className="min-w-0 flex-1 text-[15px] font-semibold leading-snug tracking-tight text-zinc-900">
          {item.link ? (
            <a
              href={item.link}
              target="_blank"
              rel="noreferrer"
              className="transition-colors hover:text-brand-700"
            >
              {item.title}
            </a>
          ) : (
            item.title
          )}
        </h2>

        <div className="flex shrink-0 items-center gap-1">
          <span
            title="Relevance"
            className="rounded-full bg-gold-50 px-2 py-0.5 text-xs font-semibold text-gold-600 ring-1 ring-gold-200"
          >
            {item.relevance}
          </span>
          <CardActions
            liked={liked}
            onFeedback={onFeedback}
            onSummarize={onSummarize}
          />
        </div>
      </div>

      {item.summary ? (
        <p className="mt-2 line-clamp-2 text-[15px] leading-relaxed text-zinc-600">
          {item.summary}
        </p>
      ) : null}

      <p className="mt-2.5 font-mono text-[11px] uppercase tracking-wider text-zinc-400">
        {item.source}
        <span className="mx-1 text-zinc-300">·</span>
        {date}
      </p>
    </article>
  );
}
