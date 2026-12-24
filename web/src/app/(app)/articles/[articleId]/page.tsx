"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useEffect, useState } from "react";
import { AddToTrack } from "@/components/AddToTrack";
import { ArticleReader } from "@/components/ArticleReader";
import { api, ApiError, type ArticleDetail } from "@/lib/api";
import { useMe } from "@/lib/useMe";

export default function ArticleStudyPage() {
  const params = useParams<{ articleId: string }>();
  const articleId = Number(params.articleId);
  const { me, error: meError } = useMe(true);
  const [article, setArticle] = useState<ArticleDetail | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    if (!Number.isFinite(articleId) || articleId <= 0) {
      setError("Article not found");
      return;
    }
    api<ArticleDetail>(`/api/items/${articleId}`)
      .then((value) => {
        if (active) setArticle(value);
      })
      .catch((cause: unknown) => {
        if (!active) return;
        if (cause instanceof ApiError && cause.status === 401) return;
        setError(cause instanceof ApiError && cause.status === 404
          ? "Article not found"
          : cause instanceof Error
            ? cause.message
            : "Could not load article");
      });
    return () => {
      active = false;
    };
  }, [articleId]);

  if (meError) return <p className="text-sm text-red-600">{meError}</p>;
  if (error) {
    return (
      <div className="rounded-2xl border border-zinc-200 bg-white p-8 text-center">
        <p className="text-sm text-zinc-600">{error}</p>
        <Link href="/stream" className="mt-4 inline-block text-sm font-medium text-brand-700 hover:underline">
          Back to stream
        </Link>
      </div>
    );
  }
  if (!me || !article) return <p className="text-sm text-zinc-500">Loading article…</p>;

  const date = article.publishedAt
    ? new Date(article.publishedAt).toLocaleDateString(undefined, {
        month: "short",
        day: "numeric",
        year: "numeric",
      })
    : null;

  return (
    <section className="mx-auto max-w-4xl space-y-5">
      <Link
        href="/stream"
        className="inline-flex items-center gap-1 text-sm text-zinc-500 transition-colors hover:text-brand-800"
      >
        ← Back to stream
      </Link>

      <header className="space-y-2">
        <h1 className="text-3xl font-semibold leading-tight tracking-tight text-zinc-900">
          {article.title ?? "Untitled article"}
        </h1>
        <div className="flex flex-wrap items-center gap-2 text-xs text-zinc-500">
          {article.source ? <span>{article.source}</span> : null}
          {date ? (
            <>
              <span className="text-zinc-300">·</span>
              <span>{date}</span>
            </>
          ) : null}
          {article.link ? (
            <>
              <span className="text-zinc-300">·</span>
              <a
                href={article.link}
                target="_blank"
                rel="noreferrer"
                className="font-medium text-brand-700 hover:underline"
              >
                Open original
              </a>
            </>
          ) : null}
        </div>
      </header>

      <AddToTrack articleId={article.articleId} />

      <div className="flex min-h-[28rem] flex-col rounded-2xl border border-zinc-200 bg-white shadow-sm">
        <ArticleReader
          articleId={article.articleId}
          title={article.title}
          link={article.link}
        />
      </div>
    </section>
  );
}
