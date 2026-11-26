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
        <h1 className="text-2xl font-semibold">What do you want to read?</h1>
        <p className="mt-2 text-sm text-slate-600">
          Describe your interests in your own words. Lodestar uses this profile to rank articles.
        </p>
      </div>
      <form onSubmit={save} className="space-y-4">
        <label htmlFor="interests" className="block text-sm font-medium">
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
          className="w-full rounded-md border border-slate-300 bg-white p-3 text-sm shadow-sm"
        />
        {error ? <p className="text-sm text-red-600">{error}</p> : null}
        <button
          type="submit"
          disabled={saving}
          className="rounded-md bg-slate-900 px-4 py-2 text-sm font-medium text-white disabled:opacity-50"
        >
          {saving ? "Saving…" : "Save interests"}
        </button>
      </form>
    </section>
  );
}
