export function Star({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true" className={className}>
      <path d="M12 2c.6 6.3 3.7 9.4 10 10-6.3.6-9.4 3.7-10 10-.6-6.3-3.7-9.4-10-10 6.3-.6 9.4-3.7 10-10Z" />
    </svg>
  );
}

export function BrandMark({ size = "md" }: { size?: "md" | "lg" }) {
  const box = size === "lg" ? "h-14 w-14 rounded-2xl" : "h-10 w-10 rounded-xl";
  const star = size === "lg" ? "h-6 w-6" : "h-5 w-5";
  return (
    <span
      className={`flex shrink-0 items-center justify-center bg-brand-900 text-gold-400 shadow-sm ${box}`}
    >
      <Star className={star} />
    </span>
  );
}
