"use client";

import { useEffect, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { api, ApiError, type Me } from "@/lib/api";
import { useMe } from "@/lib/useMe";

export default function SettingsPage() {
  const { me, error: meError } = useMe();
  const router = useRouter();
  const [interests, setInterests] = useState("");
  const [status, setStatus] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const [deleting, setDeleting] = useState(false);

  useEffect(() => {
    if (me?.interestProfile) setInterests(me.interestProfile);
  }, [me]);

  async function deleteAccount() {
    setDeleting(true);
    setError(null);
    try {
      await api("/api/me", { method: "DELETE" });
      router.replace("/login");
    } catch (cause) {
      setError(cause instanceof ApiError ? cause.message : "Could not delete your account");
      setDeleting(false);
    }
  }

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
  if (!me) return <p className="text-sm text-stone-500">Loading settings…</p>;

  return (
    <section className="space-y-8">
      <div>
        <h1 className="font-serif text-3xl font-semibold tracking-tight text-stone-900">
          Settings
        </h1>
        <p className="mt-2 text-sm text-stone-600">
          Saving new interests re-embeds your profile and refills the ranked stream.
        </p>
      </div>

      <form onSubmit={save} className="space-y-4 rounded-2xl border border-stone-200 bg-white p-6 shadow-card">
        <label htmlFor="settings-interests" className="block text-sm font-semibold text-stone-900">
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
          className="w-full rounded-xl border border-stone-300 bg-white p-3 text-sm text-stone-900 shadow-sm transition-colors hover:border-stone-400"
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
          className="rounded-xl bg-brand-900 px-5 py-2.5 text-sm font-medium text-white shadow-sm transition-colors hover:bg-brand-800 disabled:opacity-50"
        >
          {saving ? "Saving…" : "Save interests"}
        </button>
      </form>

      <section className="rounded-2xl border border-red-200 bg-red-50/50 p-6">
        <h2 className="text-lg font-semibold text-red-700">Danger zone</h2>
        {confirmingDelete ? (
          <div className="mt-3 space-y-3">
            <p className="text-sm text-stone-700">
              This permanently deletes your account, subscriptions, scores, and feedback.
              Shared articles and feeds remain.
            </p>
            <div className="flex gap-2">
              <button
                type="button"
                onClick={deleteAccount}
                disabled={deleting}
                className="rounded-xl bg-red-600 px-4 py-2 text-sm font-medium text-white shadow-sm transition-colors hover:bg-red-700 disabled:opacity-50"
              >
                {deleting ? "Deleting…" : "Confirm delete"}
              </button>
              <button
                type="button"
                onClick={() => setConfirmingDelete(false)}
                className="rounded-xl border border-stone-300 bg-white px-4 py-2 text-sm font-medium text-stone-700 transition-colors hover:bg-stone-100"
              >
                Cancel
              </button>
            </div>
          </div>
        ) : (
          <button
            type="button"
            onClick={() => setConfirmingDelete(true)}
            className="mt-3 rounded-xl border border-red-300 bg-white px-4 py-2 text-sm font-medium text-red-700 transition-colors hover:bg-red-50"
          >
            Delete account
          </button>
        )}
      </section>
    </section>
  );
}
