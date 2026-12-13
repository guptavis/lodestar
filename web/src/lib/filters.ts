export type FilterPrefs = {
  minScore: number;
  feedId: number | null;
  dateWindow: string;
};

const KEY = "lodestar.filters";

const DEFAULTS: FilterPrefs = { minScore: 40, feedId: null, dateWindow: "" };

export function sinceToHours(since: string | null): string {
  if (!since) return "";
  const hours = (Date.now() - new Date(since).getTime()) / 3_600_000;
  if (hours < 36) return "24";
  if (hours < 240) return "168";
  return "720";
}

export function hoursToSince(hours: string): string | null {
  if (!hours) return null;
  return new Date(Date.now() - Number(hours) * 3_600_000).toISOString();
}

export function loadFilterPrefs(): FilterPrefs {
  if (typeof window === "undefined") return DEFAULTS;
  try {
    const raw = window.localStorage.getItem(KEY);
    if (!raw) return DEFAULTS;
    const parsed = JSON.parse(raw) as Partial<FilterPrefs>;
    return {
      minScore: typeof parsed.minScore === "number" ? parsed.minScore : 40,
      feedId: typeof parsed.feedId === "number" ? parsed.feedId : null,
      dateWindow: typeof parsed.dateWindow === "string" ? parsed.dateWindow : "",
    };
  } catch {
    return DEFAULTS;
  }
}

export function saveFilterPrefs(prefs: FilterPrefs): void {
  if (typeof window === "undefined") return;
  try {
    window.localStorage.setItem(KEY, JSON.stringify(prefs));
  } catch {
    // ignore quota / private-mode errors
  }
}
