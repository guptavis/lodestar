import type { ScoredItem } from "@/lib/api";

export function ItemCard({
  item,
  onFeedback,
}: {
  item: ScoredItem;
  onFeedback: (action: "like" | "none" | "hide") => void;
}) {
  const date = new Date(item.publishedAt).toLocaleDateString(undefined, {
    month: "short",
    day: "numeric",
    year: "numeric",
  });
  const liked = item.feedback === "like";

  return (
    <article className="rounded-lg border border-slate-200 bg-white p-5 shadow-sm">
      <div className="flex items-start justify-between gap-4">
        <div>
          <p className="text-xs uppercase tracking-wide text-slate-500">{item.source}</p>
          <h2 className="mt-1 text-lg font-semibold text-slate-900">
            {item.link ? (
              <a href={item.link} target="_blank" rel="noreferrer" className="hover:underline">
                {item.title}
              </a>
            ) : item.title}
          </h2>
          <p className="mt-1 text-xs text-slate-500">{date}</p>
        </div>
        <span className="rounded-full bg-emerald-50 px-2 py-1 text-xs font-semibold text-emerald-700">
          {item.relevance}
        </span>
      </div>
      {item.summary ? <p className="mt-3 text-sm leading-6 text-slate-700">{item.summary}</p> : null}
      {item.reason ? <p className="mt-2 text-sm italic text-slate-500">{item.reason}</p> : null}
      <div className="mt-3 flex gap-4 text-sm">
        <button
          type="button"
          onClick={() => onFeedback(liked ? "none" : "like")}
          className={liked ? "font-semibold text-emerald-700" : "text-slate-500 hover:text-slate-900"}
        >
          {liked ? "Liked" : "Like"}
        </button>
        <button
          type="button"
          onClick={() => onFeedback("hide")}
          className="text-slate-500 hover:text-red-600"
        >
          Hide
        </button>
      </div>
    </article>
  );
}
