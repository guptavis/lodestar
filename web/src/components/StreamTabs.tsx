"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";

export function StreamTabs() {
  const pathname = usePathname();
  const tabs = [
    { href: "/stream", label: "For you" },
    { href: "/popular", label: "Popular" },
  ];

  return (
    <div className="flex items-center gap-2" role="navigation" aria-label="Read">
      {tabs.map((tab) => {
        const active = pathname.startsWith(tab.href);
        return (
          <Link
            key={tab.href}
            href={tab.href}
            aria-current={active ? "page" : undefined}
            className={`rounded-full px-3.5 py-1.5 text-sm font-medium transition-colors ${
              active
                ? "bg-brand-900 text-white"
                : "bg-white text-zinc-600 ring-1 ring-zinc-200 hover:text-zinc-900"
            }`}
          >
            {tab.label}
          </Link>
        );
      })}
    </div>
  );
}
