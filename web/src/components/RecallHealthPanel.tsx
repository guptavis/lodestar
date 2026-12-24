"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { api, ApiError, type RecallHealth } from "@/lib/api";

export function RecallHealthPanel() {
  const [health, setHealth] = useState<RecallHealth | null>(null);

  useEffect(() => {
    let active = true;
    api<RecallHealth>("/api/learning/recall-health")
      .then((value) => {
        if (active) setHealth(value);
      })
      .catch((cause: unknown) => {
        if (cause instanceof ApiError && cause.status === 401) return;
      });
    return () => {
      active = false;
    };
  }, []);

  if (!health) return null;
  const total = health.counts.needsWork + health.counts.building + health.counts.solid;
  if (total === 0 && health.weakAreas.length === 0) return null;

  return (
    <section id="recall-health" aria-labelledby="recall-health-heading" className="space-y-5">
      <div>
        <p className="font-mono text-[11px] uppercase tracking-widest text-gold-600">
          Active recall
        </p>
        <h2
          id="recall-health-heading"
          className="mt-1 text-2xl font-semibold tracking-tight text-zinc-900"
        >
          Recall health
        </h2>
        <p className="mt-2 max-w-xl text-sm leading-6 text-zinc-600">
          See what is sticking and where a few minutes of practice would help most.
        </p>
      </div>

      <div className="rounded-2xl border border-zinc-200 bg-white p-5 shadow-sm sm:p-6">
        <div className="flex flex-wrap gap-6">
          <div>
            <p className="font-mono text-[10px] uppercase tracking-widest text-zinc-400">
              Needs work
            </p>
            <p className="mt-1 text-2xl font-semibold tracking-tight text-zinc-900">
              {health.counts.needsWork}
            </p>
          </div>
          <div>
            <p className="font-mono text-[10px] uppercase tracking-widest text-zinc-400">
              Building
            </p>
            <p className="mt-1 text-2xl font-semibold tracking-tight text-zinc-900">
              {health.counts.building}
            </p>
          </div>
          <div>
            <p className="font-mono text-[10px] uppercase tracking-widest text-zinc-400">
              Solid
            </p>
            <p className="mt-1 text-2xl font-semibold tracking-tight text-zinc-900">
              {health.counts.solid}
            </p>
          </div>
        </div>

        {health.weakAreas.length > 0 ? (
          <div className="mt-5 border-t border-zinc-100 pt-5">
            <p className="font-mono text-[10px] uppercase tracking-widest text-zinc-400">
              Needs attention
            </p>
            <ul className="mt-3 space-y-2">
              {health.weakAreas.map((area) => (
                <li
                  key={`${area.articleId ?? area.title}-${area.title}`}
                  className="flex flex-col justify-between gap-1 rounded-xl border border-zinc-200 bg-[#fbfaf7] px-4 py-3 sm:flex-row sm:items-center"
                >
                  <span className="text-sm font-medium text-zinc-800">{area.title}</span>
                  <span className="text-xs text-zinc-500">
                    {`${area.weakCount} of ${area.questionCount} questions need work`}
                  </span>
                </li>
              ))}
            </ul>
          </div>
        ) : (
          <p className="mt-5 border-t border-zinc-100 pt-5 text-sm text-zinc-500">
            No weak spots right now.
          </p>
        )}

        {health.weakSpotCount > 0 ? (
          <Link
            href="/review?mode=practice"
            className="mt-5 inline-flex rounded-xl bg-brand-900 px-5 py-2.5 text-sm font-medium text-white transition-colors hover:bg-brand-800"
          >
            Practice weak spots
          </Link>
        ) : null}
      </div>
    </section>
  );
}
