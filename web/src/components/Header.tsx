"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { api } from "@/lib/api";
import { BrandMark } from "@/components/Logo";

const links = [
  { href: "/", label: "Stream" },
  { href: "/popular", label: "Popular" },
  { href: "/feeds", label: "Feeds" },
  { href: "/settings", label: "Settings" },
];

export function Header() {
  const pathname = usePathname();
  const router = useRouter();

  if (pathname === "/login") return null;

  async function logout() {
    try {
      await api("/api/logout", { method: "POST" });
    } finally {
      router.replace("/login");
    }
  }

  return (
    <header className="sticky top-0 z-20 border-b border-zinc-200/70 bg-white/85 backdrop-blur">
      <div className="mx-auto flex h-16 w-full max-w-screen-2xl items-center justify-between gap-3 px-4 sm:px-6 lg:px-10">
        <Link href="/" className="flex items-center gap-3">
          <BrandMark />
          <span className="flex flex-col leading-none">
            <span className="text-2xl font-semibold tracking-tight text-zinc-900">
              Lodestar
            </span>
            <span className="mt-1 text-xs text-zinc-500">
              Your guiding light
            </span>
          </span>
        </Link>
        <nav className="flex items-center gap-1">
          {links.map((link) => {
            const active =
              link.href === "/" ? pathname === "/" : pathname.startsWith(link.href);
            return (
              <Link
                key={link.href}
                href={link.href}
                className={`rounded-lg px-3 py-1.5 text-sm font-medium transition-colors ${
                  active
                    ? "bg-brand-900 text-white"
                    : "text-zinc-600 hover:bg-zinc-200/70 hover:text-zinc-900"
                }`}
              >
                {link.label}
              </Link>
            );
          })}
          <button
            type="button"
            onClick={logout}
            className="ml-1 rounded-lg px-3 py-1.5 text-sm font-medium text-zinc-500 transition-colors hover:bg-zinc-200/70 hover:text-zinc-900"
          >
            Log out
          </button>
        </nav>
      </div>
    </header>
  );
}
