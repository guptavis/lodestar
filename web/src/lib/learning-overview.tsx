"use client";

import { usePathname } from "next/navigation";
import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import { api, type LearningOverview } from "@/lib/api";

type LearningOverviewValue = LearningOverview & {
  refresh: () => Promise<void>;
};

const LearningOverviewContext = createContext<LearningOverviewValue>({
  dueCount: 0,
  nextDueAt: null,
  weakSpotCount: 0,
  refresh: async () => {},
});

export function LearningOverviewProvider({ children }: { children: ReactNode }) {
  const pathname = usePathname();
  const [overview, setOverview] = useState<LearningOverview>({
    dueCount: 0,
    nextDueAt: null,
    weakSpotCount: 0,
  });

  const refresh = useCallback(async () => {
    try {
      const value = await api<LearningOverview>("/api/learning/overview");
      setOverview({
        dueCount: value.dueCount ?? 0,
        nextDueAt: value.nextDueAt ?? null,
        weakSpotCount: value.weakSpotCount ?? 0,
      });
    } catch {
      // The shell remains usable if the learning overview is unavailable.
    }
  }, []);

  useEffect(() => {
    void refresh();
  }, [pathname, refresh]);

  const value = useMemo(
    () => ({ ...overview, refresh }),
    [overview, refresh],
  );

  return (
    <LearningOverviewContext.Provider value={value}>
      {children}
    </LearningOverviewContext.Provider>
  );
}

export function useLearningOverview() {
  return useContext(LearningOverviewContext);
}
