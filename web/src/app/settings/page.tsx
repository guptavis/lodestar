"use client";

import { useEffect, useState, type FormEvent } from "react";
import { api, ApiError, type Me } from "@/lib/api";
import { useMe } from "@/lib/useMe";

export default function SettingsPage() {
  const { me, error: meError } = useMe();
  const [interests, setInterests] = useState("");
  const [status, setStatus] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (me?.interestProfile) setInterests(me.interestProfile);
  }, [me]);

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSaving(true);
    setStatus(null);
    setError(null);
    try {
      await api<Me>("/api/profile", {
        method: "PUT",
        body: JSON.stringify({ interestProfile: interests }),
      });
      setStatus("Saved. Your stream will refill as rescoring completes.");
    } catch (cause) {
      setError(cause instanceof ApiError ? cause.message : "Could not save your interests");
    } finally {
      setSaving(false);
    }
  }

  if (meError) return <p className="text-sm text-red-600">{meError}</p>;
  if (!me) return <p className="text-sm text-zinc-500">Loading settings…</p>;

  return (
    <section className="space-y-8">
      <div>
        <h1 className="text-3xl font-semibold tracking-tight text-zinc-900">
          Settings
        </h1>
        <p className="mt-2 text-sm text-zinc-600">
          Saving new interests re-embeds your profile and refills the ranked stream.
        </p>
      </div>

      <form onSubmit={save} className="space-y-4 rounded-lg border border-zinc-200 bg-white p-6 ">
        <label htmlFor="settings-interests" className="block text-sm font-semibold text-zinc-900">
          Your interests
        </label>
        <textarea
          id="settings-interests"
          required
          minLength={10}
          maxLength={2000}
          rows={6}
          value={interests}
          onChange={(event) => setInterests(event.target.value)}
          className="w-full rounded-lg border border-zinc-300 bg-white p-3 text-sm text-zinc-900 shadow-sm transition-colors hover:border-zinc-400"
        />
        {status ? (
          <p className="rounded-lg bg-emerald-50 px-3 py-2 text-sm text-emerald-700 ring-1 ring-emerald-200">
            {status}
          </p>
        ) : null}
        {error ? <p className="text-sm text-red-600">{error}</p> : null}
        <button
          type="submit"
          disabled={saving}
          className="rounded-lg bg-brand-900 px-5 py-2.5 text-sm font-medium text-white shadow-sm transition-colors hover:bg-brand-800 disabled:opacity-50"
        >
          {saving ? "Saving…" : "Save interests"}
        </button>
      </form>

      {(me.likedThemes?.length > 0 || me.dislikedThemes?.length > 0) ? (
        <div className="rounded-lg border border-zinc-200 bg-white p-6">
          <h2 className="text-sm font-semibold text-zinc-900">Learned interests</h2>
          <p className="mt-1 text-xs text-zinc-500">
            Synthesized from your likes and dislikes.
          </p>
          {me.likedThemes?.length > 0 ? (
            <div className="mt-4">
              <p className="font-mono text-[10px] uppercase tracking-widest text-zinc-400">
                Likes
              </p>
              <div className="mt-1.5 flex flex-wrap gap-1.5">
                {me.likedThemes.map((theme) => (
                  <span
                    key={theme}
                    className="rounded-full bg-emerald-50 px-2.5 py-1 text-xs text-emerald-700 ring-1 ring-emerald-200"
                  >
                    {theme}
                  </span>
                ))}
              </div>
            </div>
          ) : null}
          {me.dislikedThemes?.length > 0 ? (
            <div className="mt-4">
              <p className="font-mono text-[10px] uppercase tracking-widest text-zinc-400">
                Dislikes
              </p>
              <div className="mt-1.5 flex flex-wrap gap-1.5">
                {me.dislikedThemes.map((theme) => (
                  <span
                    key={theme}
                    className="rounded-full bg-red-50 px-2.5 py-1 text-xs text-red-700 ring-1 ring-red-200"
                  >
                    {theme}
                  </span>
                ))}
              </div>
            </div>
          ) : null}
        </div>
      ) : null}
    </section>
  );
}
