import type { ReactNode } from "react";
import { AppShell } from "@/components/AppShell";
import { LearningOverviewProvider } from "@/lib/learning-overview";

export default function AppLayout({ children }: { children: ReactNode }) {
  return (
    <LearningOverviewProvider>
      <AppShell>{children}</AppShell>
    </LearningOverviewProvider>
  );
}
