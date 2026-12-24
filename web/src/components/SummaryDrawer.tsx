"use client";

import { useEffect, useRef } from "react";
import { ArticleReader } from "@/components/ArticleReader";

type FeedbackAction = "like" | "none" | "hide" | "dislike";

export function SummaryDrawer({
  articleId,
  title,
  link,
  liked,
  onFeedback,
  onClose,
}: {
  articleId: number;
  title: string | null;
  link: string | null;
  liked: boolean;
  onFeedback: (action: FeedbackAction) => void;
  onClose: () => void;
}) {
  const asideRef = useRef<HTMLElement>(null);
  const onCloseRef = useRef(onClose);
  onCloseRef.current = onClose;

  useEffect(() => {
    const previousFocus = document.activeElement instanceof HTMLElement
      ? document.activeElement
      : null;
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    asideRef.current?.focus();

    function onKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        onCloseRef.current();
        return;
      }
      if (event.key !== "Tab" || !asideRef.current) return;
      const focusable = Array.from(
        asideRef.current.querySelectorAll<HTMLElement>(
          'a[href], button:not([disabled]), input:not([disabled]), textarea:not([disabled]), select:not([disabled]), [tabindex]:not([tabindex="-1"])',
        ),
      ).filter((element) => element.getClientRects().length > 0);
      if (focusable.length === 0) {
        event.preventDefault();
        asideRef.current.focus();
        return;
      }
      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    }

    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("keydown", onKeyDown);
      document.body.style.overflow = previousOverflow;
      previousFocus?.focus();
    };
  }, []);

  return (
    <>
      <div
        className="fixed inset-0 z-40 bg-zinc-900/30 backdrop-blur-sm"
        onClick={onClose}
        aria-hidden="true"
      />
      <aside
        ref={asideRef}
        tabIndex={-1}
        role="dialog"
        aria-modal="true"
        aria-label={title ?? "Article"}
        className="fixed inset-y-0 right-0 z-50 flex w-full max-w-[760px] flex-col bg-white shadow-2xl focus:outline-none"
      >
        <ArticleReader
          articleId={articleId}
          title={title}
          link={link}
          liked={liked}
          onFeedback={onFeedback}
          onClose={onClose}
        />
      </aside>
    </>
  );
}
