import { RecallHealthPanel } from "@/components/RecallHealthPanel";
import { TracksList } from "@/components/TracksList";
import { WeeklySynthesisPanel } from "@/components/WeeklySynthesisPanel";

export default function LearnPage() {
  return (
    <section className="mx-auto max-w-4xl space-y-12">
      <div>
        <p className="font-mono text-[11px] uppercase tracking-widest text-gold-600">
          Make it stick
        </p>
        <h1 className="mt-1 text-3xl font-semibold tracking-tight text-zinc-900">Learn</h1>
        <p className="mt-2 max-w-xl text-sm leading-6 text-zinc-600">
          Look back on what connected this week, then follow a lightweight track toward a goal.
        </p>
      </div>

      <RecallHealthPanel />
      <WeeklySynthesisPanel />
      <TracksList />
    </section>
  );
}
