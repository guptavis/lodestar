"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState, type FormEvent } from "react";
import { api, ApiError, type Me } from "@/lib/api";
import { useMe } from "@/lib/useMe";

export default function OnboardingPage() {
  const router = useRouter();
  const { me } = useMe();
  const [interests, setInterests] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (me?.onboarded) {
      router.replace("/");
    }
  }, [me, router]);

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSaving(true);
    setError(null);
    try {
      await api<Me>("/api/profile", {
        method: "PUT",
        body: JSON.stringify({ interestProfile: interests }),
      });
      router.replace("/");
    } catch (cause) {
      setError(cause instanceof ApiError ? cause.message : "Could not save your interests");
    } finally {
      setSaving(false);
    }
  }

  return (
    <section className="space-y-6">
      <div>
        <h1 className="font-serif text-3xl font-semibold tracking-tight text-stone-900">
          What do you want to read?
        </h1>
        <p className="mt-2 text-sm text-stone-600">
          Describe your interests in your own words. Lodestar uses this profile to rank articles.
        </p>
      </div>
      <form onSubmit={save} className="space-y-4 rounded-2xl border border-stone-200 bg-white p-6 shadow-card">
        <label htmlFor="interests" className="block text-sm font-semibold text-stone-900">
          Your interests
        </label>
        <textarea
          id="interests"
          required
          minLength={10}
          maxLength={2000}
          rows={6}
          value={interests}
          onChange={(event) => setInterests(event.target.value)}
          placeholder="distributed systems, Java and JVM internals, database storage engines, developer tooling"
          className="w-full rounded-xl border border-stone-300 bg-white p-3 text-sm text-stone-900 shadow-sm transition-colors hover:border-stone-400"
        />
        {error ? <p className="text-sm text-red-600">{error}</p> : null}
        <button
          type="submit"
          disabled={saving}
          className="rounded-xl bg-brand-900 px-5 py-2.5 text-sm font-medium text-white shadow-sm transition-colors hover:bg-brand-800 disabled:opacity-50"
        >
          {saving ? "Saving…" : "Save interests"}
        </button>
      </form>
    </section>
  );
}
