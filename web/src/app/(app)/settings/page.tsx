"use client";

import { useEffect, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { MemorySettingsPanel } from "@/components/MemorySettingsPanel";
import { api, ApiError, type Me } from "@/lib/api";
import { useMe } from "@/lib/useMe";

export default function SettingsPage() {
  const router = useRouter();
  const { me, error: meError } = useMe();
  const [interests, setInterests] = useState("");
  const [status, setStatus] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [likedThemes, setLikedThemes] = useState<string[]>([]);
  const [dislikedThemes, setDislikedThemes] = useState<string[]>([]);
  const [confirmingReset, setConfirmingReset] = useState(false);
  const [resettingThemes, setResettingThemes] = useState(false);
  const [themeStatus, setThemeStatus] = useState<string | null>(null);
  const [themeError, setThemeError] = useState<string | null>(null);
  const [signingOut, setSigningOut] = useState(false);
  const [accountError, setAccountError] = useState<string | null>(null);
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const [deleting, setDeleting] = useState(false);

  useEffect(() => {
    if (!me) return;
    setInterests(me.interestProfile ?? "");
    setLikedThemes(me.likedThemes ?? []);
    setDislikedThemes(me.dislikedThemes ?? []);
  }, [me]);

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSaving(true);
    setStatus(null);
    setError(null);
    try {
      const saved = await api<Me>("/api/profile", {
        method: "PUT",
        body: JSON.stringify({ interestProfile: interests }),
      });
      setLikedThemes(saved.likedThemes ?? likedThemes);
      setDislikedThemes(saved.dislikedThemes ?? dislikedThemes);
      setStatus("Saved. Your stream will refill as rescoring completes.");
    } catch (cause) {
      setError(cause instanceof ApiError ? cause.message : "Could not save your interests");
    } finally {
      setSaving(false);
    }
  }

  async function resetLearnedThemes() {
    setResettingThemes(true);
    setThemeStatus(null);
    setThemeError(null);
    try {
      await api("/api/profile/themes", { method: "DELETE" });
      setLikedThemes([]);
      setDislikedThemes([]);
      setConfirmingReset(false);
      setThemeStatus("Learned interests cleared. Your stream will refill as rescoring completes.");
    } catch (cause) {
      setThemeError(cause instanceof ApiError ? cause.message : "Could not reset learned interests");
    } finally {
      setResettingThemes(false);
    }
  }

  async function signOut() {
    setSigningOut(true);
    setAccountError(null);
    try {
      await api("/api/logout", { method: "POST" });
      router.replace("/login");
    } catch (cause) {
      setAccountError(cause instanceof ApiError ? cause.message : "Could not sign out");
      setSigningOut(false);
    }
  }

  async function deleteAccount() {
    setDeleting(true);
    setAccountError(null);
    try {
      await api("/api/me", { method: "DELETE" });
      router.replace("/login");
    } catch (cause) {
      setAccountError(cause instanceof ApiError ? cause.message : "Could not delete your account");
      setDeleting(false);
    }
  }

  if (meError) return <p className="text-sm text-red-600">{meError}</p>;
  if (!me) return <p className="text-sm text-zinc-500">Loading settings…</p>;

  const themeCount = likedThemes.length + dislikedThemes.length;

  return (
    <section className="space-y-8">
      <div>
        <h1 className="text-3xl font-semibold tracking-tight text-zinc-900">
          Settings
        </h1>
        <p className="mt-2 text-sm text-zinc-600">
          Manage your account, personalization, memory, and data.
        </p>
      </div>

      <section className="rounded-lg border border-zinc-200 bg-white p-6">
        <h2 className="text-lg font-semibold text-zinc-900">Account</h2>
        <div className="mt-4 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <p className="text-sm text-zinc-700">
              <span>Signed in as</span>{" "}
              <span className="font-medium text-zinc-900">
                {me.name ?? me.email ?? "Reader"}
              </span>
            </p>
            {me.email && me.email !== me.name ? (
              <p className="mt-1 text-xs text-zinc-500">{me.email}</p>
            ) : null}
          </div>
          <button
            type="button"
            onClick={() => void signOut()}
            disabled={signingOut}
            className="w-fit rounded-lg border border-zinc-300 px-4 py-2 text-sm font-medium text-zinc-700 transition-colors hover:bg-zinc-50 disabled:opacity-50"
          >
            {signingOut ? "Signing out…" : "Sign out"}
          </button>
        </div>
      </section>

      <section className="rounded-lg border border-zinc-200 bg-white p-6">
        <h2 className="text-lg font-semibold text-zinc-900">Personalization</h2>
        <p className="mt-1 text-xs text-zinc-500">
          Saving new interests re-embeds your profile and refills the ranked stream.
        </p>
        <form onSubmit={save} className="mt-4 space-y-4">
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

        {themeCount > 0 ? (
          <div className="mt-6 border-t border-zinc-100 pt-5">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <h3 className="text-sm font-semibold text-zinc-900">Learned interests</h3>
                <p className="mt-1 text-xs text-zinc-500">
                  Synthesized from your likes and dislikes.
                </p>
              </div>
              {confirmingReset ? (
                <div className="flex flex-wrap items-center gap-2 text-xs">
                  <span className="text-zinc-600">Clear synthesized themes?</span>
                  <button
                    type="button"
                    onClick={() => void resetLearnedThemes()}
                    disabled={resettingThemes}
                    className="rounded-md bg-red-600 px-2.5 py-1.5 font-medium text-white disabled:opacity-50"
                  >
                    {resettingThemes ? "Resetting…" : "Confirm reset"}
                  </button>
                  <button
                    type="button"
                    onClick={() => setConfirmingReset(false)}
                    className="rounded-md border border-zinc-300 px-2.5 py-1.5 text-zinc-600"
                  >
                    Cancel
                  </button>
                </div>
              ) : (
                <button
                  type="button"
                  onClick={() => setConfirmingReset(true)}
                  className="text-xs font-medium text-red-700 hover:underline"
                >
                  Reset learned interests
                </button>
              )}
            </div>
            {likedThemes.length > 0 ? (
              <div className="mt-4">
                <p className="font-mono text-[10px] uppercase tracking-widest text-zinc-400">
                  Likes
                </p>
                <div className="mt-1.5 flex flex-wrap gap-1.5">
                  {likedThemes.map((theme) => (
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
            {dislikedThemes.length > 0 ? (
              <div className="mt-4">
                <p className="font-mono text-[10px] uppercase tracking-widest text-zinc-400">
                  Dislikes
                </p>
                <div className="mt-1.5 flex flex-wrap gap-1.5">
                  {dislikedThemes.map((theme) => (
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
            {themeStatus ? (
              <p className="mt-4 rounded-lg bg-emerald-50 px-3 py-2 text-sm text-emerald-700 ring-1 ring-emerald-200">
                {themeStatus}
              </p>
            ) : null}
            {themeError ? <p className="mt-3 text-sm text-red-600">{themeError}</p> : null}
          </div>
        ) : null}
        {themeCount === 0 && themeStatus ? (
          <p className="mt-4 rounded-lg bg-emerald-50 px-3 py-2 text-sm text-emerald-700 ring-1 ring-emerald-200">
            {themeStatus}
          </p>
        ) : null}
      </section>

      <MemorySettingsPanel />

      <section className="rounded-lg border border-zinc-200 bg-white p-6">
        <h2 className="text-lg font-semibold text-zinc-900">Privacy &amp; data</h2>
        <p className="mt-1 text-xs text-zinc-500">
          Articles older than the retention window are cleaned up, while learning records and
          memories stay with your account until you remove them.
        </p>
        {accountError ? <p className="mt-3 text-sm text-red-600">{accountError}</p> : null}
        <div className="mt-5 border-t border-zinc-100 pt-5">
          <h3 className="text-sm font-semibold text-red-700">Danger zone</h3>
          {confirmingDelete ? (
            <div className="mt-2 space-y-3">
              <p className="text-sm text-zinc-600">
                This permanently deletes your account, subscriptions, scores, feedback, learning
                progress, and memories. Shared articles and feeds remain.
              </p>
              <div className="flex gap-2">
                <button
                  type="button"
                  onClick={() => void deleteAccount()}
                  disabled={deleting}
                  className="rounded-lg bg-red-600 px-4 py-2 text-sm font-medium text-white disabled:opacity-50"
                >
                  {deleting ? "Deleting…" : "Confirm delete"}
                </button>
                <button
                  type="button"
                  onClick={() => setConfirmingDelete(false)}
                  className="rounded-lg border border-zinc-300 px-4 py-2 text-sm text-zinc-600"
                >
                  Cancel
                </button>
              </div>
            </div>
          ) : (
            <button
              type="button"
              onClick={() => setConfirmingDelete(true)}
              className="mt-2 rounded-lg border border-red-300 px-4 py-2 text-sm font-medium text-red-700 hover:bg-red-50"
            >
              Delete account
            </button>
          )}
        </div>
      </section>
    </section>
  );
}
