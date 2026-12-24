"use client";

import { useEffect, useRef, useState } from "react";
import Markdown, { type Components } from "react-markdown";
import { Star } from "@/components/Logo";
import { api, apiStream, type ChatMessage } from "@/lib/api";

const markdownComponents: Components = {
  h1: ({ children }) => (
    <h2 className="mb-2 mt-4 text-base font-semibold text-zinc-900 first:mt-0">
      {children}
    </h2>
  ),
  h2: ({ children }) => (
    <h2 className="mb-2 mt-4 text-base font-semibold text-zinc-900 first:mt-0">
      {children}
    </h2>
  ),
  h3: ({ children }) => (
    <h3 className="mb-1.5 mt-3 text-sm font-semibold text-zinc-900">{children}</h3>
  ),
  h4: ({ children }) => (
    <h4 className="mb-1 mt-3 text-sm font-semibold text-zinc-800">{children}</h4>
  ),
  p: ({ children }) => (
    <p className="mb-3 text-sm leading-6 text-zinc-700 last:mb-0">{children}</p>
  ),
  ul: ({ children }) => (
    <ul className="mb-3 list-disc space-y-1.5 pl-5 text-sm leading-6 text-zinc-700">
      {children}
    </ul>
  ),
  ol: ({ children }) => (
    <ol className="mb-3 list-decimal space-y-1.5 pl-5 text-sm leading-6 text-zinc-700">
      {children}
    </ol>
  ),
  li: ({ children }) => <li className="pl-0.5">{children}</li>,
  strong: ({ children }) => <strong className="font-semibold text-zinc-900">{children}</strong>,
  em: ({ children }) => <em className="italic">{children}</em>,
  blockquote: ({ children }) => (
    <blockquote className="mb-3 border-l-2 border-gold-300 pl-3 text-sm italic text-zinc-600">
      {children}
    </blockquote>
  ),
  hr: () => <hr className="my-4 border-zinc-200" />,
};

function readingTime(text: string): string {
  const words = text.trim().split(/\s+/).filter(Boolean).length;
  return `${Math.max(1, Math.round(words / 200))} min read`;
}

export function SummaryDrawer({
  articleId,
  title,
  link,
  liked,
  onFeedback,
  onClose,
}: {
  articleId: number;
  title: string | null;
  link: string | null;
  liked: boolean;
  onFeedback: (action: "like" | "none" | "hide" | "dislike") => void;
  onClose: () => void;
}) {
  const [summary, setSummary] = useState<string | null>(null);
  const [summaryLoading, setSummaryLoading] = useState(true);
  const [summaryError, setSummaryError] = useState(false);
  const [copied, setCopied] = useState(false);
  const [tab, setTab] = useState<"summary" | "chat">("summary");
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [input, setInput] = useState("");
  const [sending, setSending] = useState(false);
  const [historyLoaded, setHistoryLoaded] = useState(false);
  const chatScrollRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    let active = true;
    api<ChatMessage[]>(`/api/items/${articleId}/chat`)
      .then((value) => {
        if (active) setMessages(value);
      })
      .catch(() => {})
      .finally(() => {
        if (active) setHistoryLoaded(true);
      });
    return () => {
      active = false;
    };
  }, [articleId]);

  useEffect(() => {
    let active = true;
    (async () => {
      let text = "";
      try {
        for await (const delta of apiStream(`/api/items/${articleId}/summary`, { method: "POST" })) {
          if (!active) return;
          text += delta;
          setSummary(text);
        }
        if (active) setSummaryLoading(false);
      } catch {
        if (active) {
          setSummaryLoading(false);
          setSummaryError(true);
        }
      }
    })();
    return () => {
      active = false;
    };
  }, [articleId]);

  useEffect(() => {
    if (tab !== "chat") return;
    const el = chatScrollRef.current;
    if (el) el.scrollTo({ top: el.scrollHeight });
  }, [tab, messages]);

  async function send() {
    const message = input.trim();
    if (!message || sending) return;
    setInput("");
    setSending(true);
    setMessages((current) => [...current, { role: "user", content: message }]);
    let reply = "";
    try {
      for await (const delta of apiStream(`/api/items/${articleId}/chat`, {
        method: "POST",
        body: JSON.stringify({ message }),
      })) {
        reply += delta;
        setMessages((current) => {
          const next = [...current];
          const last = next[next.length - 1];
          if (last && last.role === "assistant") {
            next[next.length - 1] = { ...last, content: reply };
          } else {
            next.push({ role: "assistant", content: reply });
          }
          return next;
        });
      }
    } catch {
      setMessages((current) => [
        ...current,
        { role: "assistant", content: "Could not get a reply." },
      ]);
    } finally {
      setSending(false);
    }
  }

  async function copy() {
    if (!summary) return;
    try {
      await navigator.clipboard.writeText(summary);
      setCopied(true);
      setTimeout(() => setCopied(false), 1500);
    } catch {
      // clipboard unavailable
    }
  }

  const tabClass = (active: boolean) =>
    `-mb-px border-b-2 px-0.5 pb-2.5 pt-2 font-mono text-[11px] uppercase tracking-widest transition-colors ${
      active
        ? "border-brand-900 text-zinc-900"
        : "border-transparent text-zinc-400 hover:text-zinc-700"
    }`;

  return (
    <>
      <div
        className="fixed inset-0 z-40 bg-zinc-900/30 backdrop-blur-sm"
        onClick={onClose}
        aria-hidden="true"
      />
      <aside
        role="dialog"
        aria-modal="true"
        aria-label="Summary"
        className="fixed inset-y-0 right-0 z-50 flex w-full max-w-[760px] flex-col bg-white shadow-2xl"
      >
        <div className="flex items-start justify-between gap-3 px-5 pb-1 pt-4">
          <h2 className="line-clamp-2 text-base font-semibold leading-snug text-zinc-900">
            {title ?? "Summary"}
          </h2>
          <div className="flex shrink-0 items-center gap-1">
            {link ? (
              <a
                href={link}
                target="_blank"
                rel="noreferrer"
                className="rounded-md p-1.5 text-zinc-500 transition-colors hover:bg-zinc-100 hover:text-zinc-900"
                title="Open original"
              >
                <svg
                  viewBox="0 0 20 20"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth="1.5"
                  className="h-5 w-5"
                  aria-hidden="true"
                >
                  <path
                    d="M8 5H5.5A1.5 1.5 0 0 0 4 6.5v8A1.5 1.5 0 0 0 5.5 16h8a1.5 1.5 0 0 0 1.5-1.5V12M12 4h4v4M16 4l-8 8"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                  />
                </svg>
              </a>
            ) : null}
            <button
              type="button"
              onClick={copy}
              aria-label="Copy summary"
              title="Copy summary"
              className="rounded-md p-1.5 text-zinc-500 transition-colors hover:bg-zinc-100 hover:text-zinc-900"
            >
              {copied ? (
                <svg
                  viewBox="0 0 20 20"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth="1.5"
                  className="h-5 w-5"
                  aria-hidden="true"
                >
                  <path d="M5 10l3 3 7-7" strokeLinecap="round" strokeLinejoin="round" />
                </svg>
              ) : (
                <svg
                  viewBox="0 0 20 20"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth="1.5"
                  className="h-5 w-5"
                  aria-hidden="true"
                >
                  <path
                    d="M7 6V4.5A1.5 1.5 0 0 1 8.5 3h7A1.5 1.5 0 0 1 17 4.5v7a1.5 1.5 0 0 1-1.5 1.5H14M4.5 7h7A1.5 1.5 0 0 1 13 8.5v7a1.5 1.5 0 0 1-1.5 1.5h-7A1.5 1.5 0 0 1 3 15.5v-7A1.5 1.5 0 0 1 4.5 7Z"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                  />
                </svg>
              )}
            </button>
            <button
              type="button"
              onClick={onClose}
              aria-label="Close"
              className="rounded-md p-1.5 text-zinc-500 transition-colors hover:bg-zinc-100 hover:text-zinc-900"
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
        </div>

        <div role="tablist" aria-label="Summary drawer" className="flex gap-6 border-b border-zinc-200 px-5">
          <button
            type="button"
            role="tab"
            id="summary-tab"
            aria-selected={tab === "summary"}
            aria-controls="summary-panel"
            onClick={() => setTab("summary")}
            className={tabClass(tab === "summary")}
          >
            Summary
          </button>
          <button
            type="button"
            role="tab"
            id="chat-tab"
            aria-selected={tab === "chat"}
            aria-controls="chat-panel"
            onClick={() => setTab("chat")}
            className={tabClass(tab === "chat")}
          >
            Discuss
          </button>
        </div>

        {tab === "summary" ? (
          <div
            role="tabpanel"
            id="summary-panel"
            aria-labelledby="summary-tab"
            className="flex-1 overflow-y-auto px-5 py-4"
          >
            {summaryError ? (
              <p className="flex items-center gap-2 text-sm text-zinc-500">
                <Star className="h-4 w-4 text-gold-500" /> Could not summarize this article.
              </p>
            ) : summary ? (
              <>
                <Markdown components={markdownComponents}>{summary}</Markdown>
                {summaryLoading ? null : (
                  <div className="mt-4 flex items-center gap-2 border-t border-zinc-100 pt-3 text-xs text-zinc-400">
                    <span>{readingTime(summary)}</span>
                    <span className="text-zinc-300">·</span>
                    <span>AI-generated summary</span>
                    <span className="ml-auto flex items-center gap-2">
                      <button
                        type="button"
                        onClick={() => onFeedback(liked ? "none" : "like")}
                        className={liked ? "text-gold-600" : "hover:text-zinc-700"}
                      >
                        {liked ? "Liked" : "Like"}
                      </button>
                      <button
                        type="button"
                        onClick={() => onFeedback("hide")}
                        className="hover:text-zinc-700"
                      >
                        Hide
                      </button>
                    </span>
                  </div>
                )}
              </>
            ) : summaryLoading ? (
              <div className="space-y-3">
                <div className="h-4 w-full animate-pulse rounded bg-zinc-200" />
                <div className="h-4 w-5/6 animate-pulse rounded bg-zinc-200" />
                <div className="h-4 w-3/4 animate-pulse rounded bg-zinc-100" />
              </div>
            ) : null}
          </div>
        ) : (
          <div
            role="tabpanel"
            id="chat-panel"
            aria-labelledby="chat-tab"
            className="flex min-h-0 flex-1 flex-col"
          >
            <div ref={chatScrollRef} className="flex-1 space-y-3 overflow-y-auto px-5 py-4">
              {historyLoaded && messages.length === 0 ? (
                <p className="text-sm text-zinc-400">Ask a question about this article.</p>
              ) : null}
              {messages.map((message, index) => (
                <div key={index} className={message.role === "user" ? "ml-8" : "mr-8"}>
                  <div
                    className={
                      message.role === "user"
                        ? "rounded-lg bg-brand-900 px-3 py-2 text-sm text-white"
                        : "rounded-lg border border-zinc-200 bg-zinc-50 px-3 py-2"
                    }
                  >
                    {message.role === "user" ? (
                      <p className="whitespace-pre-wrap break-words">{message.content}</p>
                    ) : (
                      <Markdown components={markdownComponents}>{message.content}</Markdown>
                    )}
                  </div>
                </div>
              ))}
              {sending ? (
                <div className="mr-8">
                  <div className="h-4 w-24 animate-pulse rounded bg-zinc-200" />
                </div>
              ) : null}
            </div>
            <form
              className="flex gap-2 border-t border-zinc-200 px-5 py-3"
              onSubmit={(event) => {
                event.preventDefault();
                void send();
              }}
            >
              <input
                value={input}
                onChange={(event) => setInput(event.target.value)}
                placeholder="Ask about this article…"
                className="min-w-0 flex-1 rounded-lg border border-zinc-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
              />
              <button
                type="submit"
                disabled={sending || !input.trim()}
                className="rounded-lg bg-brand-900 px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-brand-800 disabled:opacity-50"
              >
                Send
              </button>
            </form>
          </div>
        )}
      </aside>
    </>
  );
}
