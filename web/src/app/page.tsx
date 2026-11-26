"use client";

import Link from "next/link";
import { useMe } from "@/lib/useMe";

export default function HomePage() {
  const { me, error } = useMe(true);

  if (error) {
    return <p className="text-sm text-red-600">{error}</p>;
  }
  if (!me) {
    return <p className="text-sm text-slate-500">Loading your stream…</p>;
  }
  return (
    <section className="space-y-4">
      <h1 className="text-2xl font-semibold">Your ranked stream is being prepared</h1>
      <p className="text-sm text-slate-600">
        Add a few feeds and Lodestar will start ranking articles against your interests.
      </p>
      <Link href="/feeds" className="inline-block rounded-md bg-slate-900 px-4 py-2 text-sm text-white">
        Add feeds
      </Link>
    </section>
  );
}
