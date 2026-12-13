import Markdown, { type Components } from "react-markdown";
import { Star } from "@/components/Logo";

const markdownComponents: Components = {
  h1: ({ children }) => (
    <h2 className="mb-2 mt-4 font-serif text-base font-semibold text-stone-900 first:mt-0">
      {children}
    </h2>
  ),
  h2: ({ children }) => (
    <h2 className="mb-2 mt-4 font-serif text-base font-semibold text-stone-900 first:mt-0">
      {children}
    </h2>
  ),
  h3: ({ children }) => (
    <h3 className="mb-1.5 mt-3 text-sm font-semibold text-stone-900">{children}</h3>
  ),
  h4: ({ children }) => (
    <h4 className="mb-1 mt-3 text-sm font-semibold text-stone-800">{children}</h4>
  ),
  p: ({ children }) => (
    <p className="mb-3 text-sm leading-6 text-stone-700 last:mb-0">{children}</p>
  ),
  ul: ({ children }) => (
    <ul className="mb-3 list-disc space-y-1.5 pl-5 text-sm leading-6 text-stone-700">
      {children}
    </ul>
  ),
  ol: ({ children }) => (
    <ol className="mb-3 list-decimal space-y-1.5 pl-5 text-sm leading-6 text-stone-700">
      {children}
    </ol>
  ),
  li: ({ children }) => <li className="pl-0.5">{children}</li>,
  strong: ({ children }) => <strong className="font-semibold text-stone-900">{children}</strong>,
  em: ({ children }) => <em className="italic">{children}</em>,
  blockquote: ({ children }) => (
    <blockquote className="mb-3 border-l-2 border-gold-300 pl-3 text-sm italic text-stone-600">
      {children}
    </blockquote>
  ),
  hr: () => <hr className="my-4 border-stone-200" />,
};

export function SummaryDrawer({
  title,
  summary,
  loading,
  onClose,
}: {
  title: string | null;
  summary: string | null;
  loading: boolean;
  onClose: () => void;
}) {
  return (
    <>
      <div
        className="fixed inset-0 z-40 bg-stone-900/30 backdrop-blur-sm"
        onClick={onClose}
        aria-hidden="true"
      />
      <aside
        role="dialog"
        aria-modal="true"
        aria-label="Summary"
        className="fixed inset-y-0 right-0 z-50 flex w-full max-w-[620px] flex-col bg-white shadow-2xl"
      >
        <div className="flex items-start justify-between gap-3 border-b border-stone-200 px-5 py-4">
          <div className="min-w-0">
            <p className="text-xs font-semibold uppercase tracking-wide text-gold-600">
              Summary
            </p>
            <h2 className="mt-0.5 font-serif text-lg font-semibold leading-snug text-stone-900">
              {title ?? "Summary"}
            </h2>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="rounded-md p-1.5 text-stone-500 transition-colors hover:bg-stone-100 hover:text-stone-900"
          >
            <svg
              viewBox="0 0 20 20"
              fill="none"
              stroke="currentColor"
              strokeWidth="1.5"
              aria-hidden="true"
              className="h-5 w-5"
            >
              <path d="M5 5l10 10M15 5L5 15" strokeLinecap="round" />
            </svg>
          </button>
        </div>

        <div className="flex-1 overflow-y-auto px-5 py-4">
          {loading ? (
            <div className="space-y-3">
              <div className="h-4 w-full animate-pulse rounded bg-stone-200" />
              <div className="h-4 w-5/6 animate-pulse rounded bg-stone-200" />
              <div className="h-4 w-3/4 animate-pulse rounded bg-stone-100" />
              <div className="h-4 w-full animate-pulse rounded bg-stone-100" />
              <div className="h-4 w-2/3 animate-pulse rounded bg-stone-100" />
            </div>
          ) : summary ? (
            <Markdown components={markdownComponents}>{summary}</Markdown>
          ) : (
            <p className="flex items-center gap-2 text-sm text-stone-500">
              <Star className="h-4 w-4 text-gold-500" />
              Could not summarize this article.
            </p>
          )}
        </div>
      </aside>
    </>
  );
}
