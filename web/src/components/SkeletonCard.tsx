export function SkeletonCard() {
  return (
    <div className="animate-pulse rounded-xl border border-stone-200 bg-white px-4 py-3">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0 flex-1 space-y-2">
          <div className="h-4 w-3/4 rounded bg-stone-200" />
          <div className="h-3 w-2/5 rounded bg-stone-100" />
        </div>
        <div className="h-6 w-9 rounded-full bg-stone-100" />
      </div>
      <div className="mt-3 space-y-1.5">
        <div className="h-3 w-full rounded bg-stone-100" />
        <div className="h-3 w-5/6 rounded bg-stone-100" />
      </div>
    </div>
  );
}
