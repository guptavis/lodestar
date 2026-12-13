import type { ScoredItem } from "@/lib/api";
import { Star } from "@/components/Logo";

function Heart({ filled }: { filled?: boolean }) {
  return (
    <svg
      viewBox="0 0 20 20"
      fill={filled ? "currentColor" : "none"}
      stroke="currentColor"
      strokeWidth="1.5"
      aria-hidden="true"
      className="h-4 w-4"
    >
      <path
        strokeLinecap="round"
        strokeLinejoin="round"
        d="M3.172 5.172a4 4 0 0 1 5.656 0L10 6.343l1.172-1.171a4 4 0 1 1 5.656 5.656L10 17.657l-6.828-6.829a4 4 0 0 1 0-5.656Z"
      />
    </svg>
  );
}

function EyeOff() {
  return (
    <svg
      viewBox="0 0 20 20"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.5"
      aria-hidden="true"
      className="h-4 w-4"
    >
      <path
        strokeLinecap="round"
        strokeLinejoin="round"
        d="M3.28 3.28a.75.75 0 0 0-1.06 1.06l14.44 14.44a.75.75 0 1 0 1.06-1.06L3.28 3.28Z"
      />
      <path
        strokeLinecap="round"
        strokeLinejoin="round"
        d="M11.07 11.07a2.25 2.25 0 1 1-3.18-3.18M8.1 5.15A8.6 8.6 0 0 1 10 5c3.85 0 7 3 8.5 5a13.6 13.6 0 0 1-2.06 2.54M5.42 7.04C3.9 8.16 2.7 9.61 1.5 10c1.5 2 4.65 5 8.5 5 .62 0 1.22-.08 1.79-.22"
      />
    </svg>
  );
}

function ThumbsDown() {
  return (
    <svg
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.5"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      className="h-4 w-4"
    >
      <path d="M7.49809 15.25H4.37227C3.34564 15.25 2.4267 14.556 2.31801 13.5351C2.27306 13.1129 2.25 12.6841 2.25 12.25C2.25 9.40238 3.24188 6.78642 4.899 4.72878C5.2866 4.24749 5.88581 4 6.50377 4L10.5198 4C11.0034 4 11.4839 4.07798 11.9428 4.23093L15.0572 5.26908C15.5161 5.42203 15.9966 5.5 16.4803 5.5L17.7745 5.5M7.49809 15.25C8.11638 15.25 8.48896 15.974 8.22337 16.5323C7.75956 17.5074 7.5 18.5984 7.5 19.75C7.5 20.9926 8.50736 22 9.75 22C10.1642 22 10.5 21.6642 10.5 21.25V20.6166C10.5 20.0441 10.6092 19.4769 10.8219 18.9454C11.1257 18.1857 11.7523 17.6144 12.4745 17.2298C13.5883 16.6366 14.5627 15.8162 15.3359 14.8303C15.8335 14.1958 16.5611 13.75 17.3674 13.75H17.7511M7.49809 15.25H9.7M17.7745 5.5C17.7851 5.55001 17.802 5.59962 17.8258 5.6478C18.4175 6.84708 18.75 8.19721 18.75 9.625C18.75 11.1117 18.3895 12.5143 17.7511 13.75M17.7745 5.5C17.6975 5.13534 17.9575 4.75 18.3493 4.75H19.2571C20.1458 4.75 20.9701 5.26802 21.2294 6.11804C21.5679 7.22737 21.75 8.40492 21.75 9.625C21.75 11.1775 21.4552 12.6611 20.9185 14.0229C20.6135 14.797 19.8327 15.25 19.0006 15.25H17.9479C17.476 15.25 17.2027 14.6941 17.4477 14.2907C17.5548 14.1144 17.6561 13.934 17.7511 13.75" />
    </svg>
  );
}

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
    <article className="group rounded-xl border border-stone-200 bg-white px-4 py-3 shadow-card transition-shadow hover:shadow-card-hover">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0 flex-1">
          <h2 className="font-serif text-base font-semibold leading-snug text-stone-900">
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
          <p className="mt-1 text-xs text-stone-500">
            <span className="font-medium text-stone-600">{item.source}</span>
            {" · "}
            {date}
          </p>
        </div>

        <div className="flex shrink-0 items-center gap-1">
          <span
            title="Relevance"
            className="rounded-full bg-gold-50 px-2 py-0.5 text-xs font-semibold text-gold-600 ring-1 ring-gold-200"
          >
            {item.relevance}
          </span>
          <button
            type="button"
            onClick={() => onFeedback(liked ? "none" : "like")}
            aria-label={liked ? "Liked" : "Like"}
            title={liked ? "Liked" : "Like"}
            className={`rounded-md p-1.5 transition-colors ${
              liked
                ? "text-gold-600 hover:bg-gold-50"
                : "text-stone-400 hover:bg-stone-100 hover:text-stone-700"
            }`}
          >
            <Heart filled={liked} />
          </button>
          <button
            type="button"
            onClick={() => onFeedback("dislike")}
            aria-label="Dislike"
            title="Dislike"
            className="rounded-md p-1.5 text-stone-400 transition-colors hover:bg-stone-100 hover:text-red-600"
          >
            <ThumbsDown />
          </button>
          <button
            type="button"
            onClick={() => onFeedback("hide")}
            aria-label="Hide"
            title="Hide from list"
            className="rounded-md p-1.5 text-stone-400 transition-colors hover:bg-stone-100 hover:text-stone-700"
          >
            <EyeOff />
          </button>
          <button
            type="button"
            onClick={onSummarize}
            aria-label="Summarize"
            title="Summarize"
            className="rounded-md p-1.5 text-stone-400 transition-colors hover:bg-stone-100 hover:text-stone-700"
          >
            <svg
              viewBox="0 0 20 20"
              fill="none"
              stroke="currentColor"
              strokeWidth="1.5"
              aria-hidden="true"
              className="h-4 w-4"
            >
              <path d="M4 6h12M4 10h12M4 14h8" strokeLinecap="round" />
            </svg>
          </button>
        </div>
      </div>

      {item.summary ? (
        <p className="mt-2 line-clamp-2 text-sm leading-6 text-stone-700">{item.summary}</p>
      ) : null}
      {item.reason ? (
        <div className="mt-1.5 flex items-start gap-1 text-xs text-stone-500">
          <Star className="mt-px h-3 w-3 shrink-0 text-gold-500" />
          <span className="line-clamp-1">{item.reason}</span>
        </div>
      ) : null}
    </article>
  );
}
