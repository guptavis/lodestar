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
  if (!me) return <p className="text-sm text-slate-500">Loading settings…</p>;

  return (
    <section className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold">Settings</h1>
        <p className="mt-1 text-sm text-slate-600">
          Saving new interests re-embeds your profile and refills the ranked stream.
        </p>
      </div>
      <form onSubmit={save} className="space-y-4">
        <label htmlFor="settings-interests" className="block text-sm font-medium">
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
          className="w-full rounded-md border border-slate-300 bg-white p-3 text-sm shadow-sm"
        />
        {status ? <p className="text-sm text-emerald-700">{status}</p> : null}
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
