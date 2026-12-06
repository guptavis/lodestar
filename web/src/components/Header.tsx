"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { api } from "@/lib/api";

const links = [
  { href: "/", label: "Stream" },
  { href: "/feeds", label: "Feeds" },
  { href: "/discover", label: "Discover" },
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
    <header className="border-b border-slate-200 bg-white">
      <div className="mx-auto flex max-w-3xl items-center justify-between px-4 py-3">
        <Link href="/" className="text-lg font-semibold tracking-tight">
          Lodestar
        </Link>
        <nav className="flex items-center gap-4 text-sm">
          {links.map((link) => (
            <Link
              key={link.href}
              href={link.href}
              className={pathname === link.href ? "font-semibold text-slate-900" : "text-slate-600"}
            >
              {link.label}
            </Link>
          ))}
          <button type="button" onClick={logout} className="text-slate-600 hover:text-slate-900">
            Log out
          </button>
        </nav>
      </div>
    </header>
  );
}
