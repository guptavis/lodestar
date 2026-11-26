export default function LoginPage() {
  return (
    <section className="mx-auto mt-16 max-w-md rounded-lg border border-slate-200 bg-white p-8 text-center shadow-sm">
      <h1 className="text-2xl font-semibold">Lodestar</h1>
      <p className="mt-2 text-sm text-slate-600">
        A ranked, AI-curated reading stream for your RSS feeds.
      </p>
      <a
        href="/oauth2/authorization/google"
        className="mt-6 inline-block rounded-md bg-slate-900 px-4 py-2 text-sm font-medium text-white"
      >
        Continue with Google
      </a>
    </section>
  );
}
