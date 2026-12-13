import { BrandMark } from "@/components/Logo";

export default function LoginPage() {
  return (
    <section className="mx-auto flex min-h-[calc(100vh-4rem)] max-w-md flex-col items-center justify-center px-4 text-center">
      <BrandMark size="lg" />
      <h1 className="mt-6 text-4xl font-semibold tracking-tight text-zinc-900">
        Lodestar
      </h1>
      <p className="mt-3 max-w-xs text-sm leading-6 text-zinc-600">
        A ranked, AI-curated reading stream for your RSS feeds.
      </p>
      <a
        href="/oauth2/authorization/google"
        className="mt-8 inline-flex items-center gap-2 rounded-lg bg-brand-900 px-6 py-2.5 text-sm font-medium text-white transition-colors hover:bg-brand-800"
      >
        Continue with Google
      </a>
    </section>
  );
}
