"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import type { ReactNode } from "react";
import { BrandMark } from "@/components/Logo";
import { api } from "@/lib/api";
import { useLearningOverview } from "@/lib/learning-overview";

type NavItem = {
  href: string;
  label: string;
  icon: ReactNode;
  matches?: (pathname: string) => boolean;
};

function Icon({ children }: { children: ReactNode }) {
  return (
    <svg
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.7"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      className="h-[18px] w-[18px] shrink-0"
    >
      {children}
    </svg>
  );
}

function TodayIcon() {
  return (
    <Icon>
      <path d="M12 3v2M5.6 5.6l1.4 1.4M3 12h2M19 12h2M16.9 6.9 18.4 5.4" />
      <path d="M7 15a5 5 0 0 1 10 0M5 19h14M8 22h8" />
    </Icon>
  );
}

function ReadIcon() {
  return (
    <Icon>
      <path d="M4 5.5A2.5 2.5 0 0 1 6.5 3H20v16H6.5A2.5 2.5 0 0 0 4 21.5v-16Z" />
      <path d="M4 19a2.5 2.5 0 0 1 2.5-2.5H20" />
    </Icon>
  );
}

function ReviewIcon() {
  return (
    <Icon>
      <path d="M4 5.5A2.5 2.5 0 0 1 6.5 3H20v15H6.5A2.5 2.5 0 0 0 4 20.5v-15Z" />
      <path d="m8.5 10.5 2 2 4.5-4.5M8.5 16.5h7" />
    </Icon>
  );
}

function LearnIcon() {
  return (
    <Icon>
      <path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20" />
      <path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2Z" />
      <path d="M8 7h8M8 10.5h6" />
    </Icon>
  );
}

function FeedsIcon() {
  return (
    <Icon>
      <circle cx="6.5" cy="17.5" r="1.2" fill="currentColor" stroke="none" />
      <path d="M5.5 11a7.5 7.5 0 0 1 7.5 7.5M5.5 5a13.5 13.5 0 0 1 13.5 13.5" />
    </Icon>
  );
}

function SettingsIcon() {
  return (
    <Icon>
      <circle cx="12" cy="12" r="3" />
      <path d="M12 2v3M12 19v3M4.93 4.93l2.12 2.12M16.95 16.95l2.12 2.12M2 12h3M19 12h3M4.93 19.07l2.12-2.12M16.95 7.05l2.12-2.12" />
    </Icon>
  );
}

const navItems: NavItem[] = [
  {
    href: "/",
    label: "Today",
    icon: <TodayIcon />,
    matches: (pathname) => pathname === "/",
  },
  {
    href: "/stream",
    label: "Read",
    icon: <ReadIcon />,
    matches: (pathname) =>
      pathname.startsWith("/stream") ||
      pathname.startsWith("/popular") ||
      pathname.startsWith("/articles"),
  },
  {
    href: "/review",
    label: "Review",
    icon: <ReviewIcon />,
    matches: (pathname) => pathname.startsWith("/review"),
  },
  {
    href: "/learn",
    label: "Learn",
    icon: <LearnIcon />,
    matches: (pathname) =>
      pathname.startsWith("/learn") || pathname.startsWith("/tracks"),
  },
];

const secondaryItems: NavItem[] = [
  {
    href: "/feeds",
    label: "Feeds",
    icon: <FeedsIcon />,
    matches: (pathname) => pathname.startsWith("/feeds"),
  },
  {
    href: "/settings",
    label: "Settings",
    icon: <SettingsIcon />,
    matches: (pathname) => pathname.startsWith("/settings"),
  },
];

function isActive(item: NavItem, pathname: string): boolean {
  return item.matches ? item.matches(pathname) : pathname.startsWith(item.href);
}

function reviewLabel(dueCount: number): string {
  return dueCount > 0 ? `Review, ${dueCount} due` : "Review";
}

export function AppShell({ children }: { children: ReactNode }) {
  const pathname = usePathname();
  const router = useRouter();
  const { dueCount } = useLearningOverview();

  async function logout() {
    try {
      await api("/api/logout", { method: "POST" });
    } finally {
      router.replace("/login");
    }
  }

  return (
    <div className="min-h-screen bg-[#f7f5f0]">
      <aside className="fixed inset-y-0 left-0 z-30 hidden w-[220px] flex-col bg-brand-950 text-brand-100 lg:flex">
        <Link
          href="/"
          aria-label="Lodestar"
          className="flex items-center gap-3 px-5 pb-7 pt-6"
        >
          <BrandMark />
          <span className="flex flex-col leading-none">
            <span className="text-xl font-semibold tracking-tight text-white">Lodestar</span>
            <span className="mt-1 text-[11px] text-brand-300">Read. Recall. Learn.</span>
          </span>
        </Link>

        <nav aria-label="Learning" className="flex-1 space-y-1 px-3">
          {navItems.map((item) => {
            const active = isActive(item, pathname);
            const label = item.href === "/review" ? reviewLabel(dueCount) : item.label;
            return (
              <Link
                key={item.href}
                href={item.href}
                aria-label={label}
                aria-current={active ? "page" : undefined}
                className={`flex items-center gap-3 rounded-xl px-3 py-2.5 text-sm font-medium transition-colors ${
                  active
                    ? "bg-white/10 text-white"
                    : "text-brand-200 hover:bg-white/5 hover:text-white"
                }`}
              >
                <span className={active ? "text-gold-400" : "text-brand-300"}>{item.icon}</span>
                <span>{item.label}</span>
                {item.href === "/review" && dueCount > 0 ? (
                  <span className="ml-auto rounded-full bg-gold-400 px-1.5 py-0.5 text-[10px] font-bold leading-none text-brand-950">
                    {dueCount}
                  </span>
                ) : null}
              </Link>
            );
          })}
        </nav>

        <div className="space-y-1 border-t border-white/10 px-3 py-4">
          {secondaryItems.map((item) => {
            const active = isActive(item, pathname);
            return (
              <Link
                key={item.href}
                href={item.href}
                aria-current={active ? "page" : undefined}
                className={`flex items-center gap-3 rounded-xl px-3 py-2 text-sm transition-colors ${
                  active
                    ? "bg-white/10 text-white"
                    : "text-brand-300 hover:bg-white/5 hover:text-white"
                }`}
              >
                {item.icon}
                <span>{item.label}</span>
              </Link>
            );
          })}
          <button
            type="button"
            onClick={() => void logout()}
            className="mt-2 w-full rounded-xl px-3 py-2 text-left text-sm text-brand-300 transition-colors hover:bg-white/5 hover:text-white"
          >
            Log out
          </button>
        </div>
      </aside>

      <header className="sticky top-0 z-20 flex h-14 items-center justify-between gap-3 border-b border-zinc-200/80 bg-[#f7f5f0]/95 px-4 backdrop-blur lg:hidden">
        <Link href="/" aria-label="Lodestar" className="flex items-center gap-2.5">
          <BrandMark />
          <span className="text-lg font-semibold tracking-tight text-zinc-900">Lodestar</span>
        </Link>
        <div className="flex items-center gap-3 text-xs font-medium text-zinc-500">
          <Link href="/feeds" className="hover:text-zinc-900">
            Feeds
          </Link>
          <Link href="/settings" className="hover:text-zinc-900">
            Settings
          </Link>
          <button type="button" onClick={() => void logout()} className="hover:text-zinc-900">
            Log out
          </button>
        </div>
      </header>

      <div className="lg:pl-[220px]">
        <main className="mx-auto w-full max-w-screen-2xl px-4 pb-28 pt-6 sm:px-6 lg:px-10 lg:pb-12 lg:pt-10">
          {children}
        </main>
      </div>

      <nav
        aria-label="Learning"
        className="fixed inset-x-0 bottom-0 z-30 grid grid-cols-4 border-t border-zinc-200 bg-white/95 pb-[env(safe-area-inset-bottom)] backdrop-blur lg:hidden"
      >
        {navItems.map((item) => {
          const active = isActive(item, pathname);
          const label = item.href === "/review" ? reviewLabel(dueCount) : item.label;
          return (
            <Link
              key={item.href}
              href={item.href}
              aria-label={label}
              aria-current={active ? "page" : undefined}
              className={`relative flex min-h-14 flex-col items-center justify-center gap-1 px-1 py-2 text-[11px] font-medium ${
                active ? "text-brand-800" : "text-zinc-500"
              }`}
            >
              <span className={active ? "text-brand-700" : "text-zinc-400"}>{item.icon}</span>
              <span>{item.label}</span>
              {item.href === "/review" && dueCount > 0 ? (
                <span className="absolute right-2 top-1.5 rounded-full bg-gold-500 px-1.5 py-0.5 text-[9px] font-bold leading-none text-white">
                  {dueCount}
                </span>
              ) : null}
            </Link>
          );
        })}
      </nav>
    </div>
  );
}
