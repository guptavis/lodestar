export type Me = {
  id: string;
  email: string | null;
  name: string | null;
  interestProfile: string | null;
  onboarded: boolean;
  profileVersion: number;
  likedThemes: string[];
  dislikedThemes: string[];
};

export type Feed = {
  id: number;
  feedUrl: string;
  siteUrl: string | null;
  title: string | null;
  description: string | null;
  lastPolledAt: string | null;
  lastError: string | null;
  consecutiveFailures: number;
  failing: boolean;
};

export type DiscoveryCandidate = {
  title: string;
  feedUrl: string;
  siteUrl: string | null;
  reason: string;
  valid: boolean;
  error: string | null;
  sampleTitles: string[];
};

export type ScoredItem = {
  articleId: number;
  feedId: number;
  title: string;
  link: string | null;
  source: string | null;
  publishedAt: string;
  relevance: number;
  summary: string | null;
  reason: string | null;
  feedback: "like" | "hide" | null;
};

export type StreamPage = {
  items: ScoredItem[];
  page: number;
  size: number;
  hasMore: boolean;
};

export type PopularItem = {
  articleId: number;
  title: string;
  url: string;
  score: number;
  comments: number;
  domain: string | null;
  submittedAt: string | null;
};

export type ChatMessage = {
  role: "user" | "assistant";
  content: string;
  createdAt?: string;
};

export type ProblemDetails = {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  errors?: { field: string; message: string }[];
};

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly problem: ProblemDetails | null,
  ) {
    super(problem?.detail ?? problem?.title ?? `Request failed with status ${status}`);
  }
}

function csrfToken(): string | null {
  if (typeof document === "undefined") return null;
  const cookie = document.cookie
    .split("; ")
    .find((value) => value.startsWith("XSRF-TOKEN="));
  return cookie ? decodeURIComponent(cookie.split("=").slice(1).join("=")) : null;
}

export async function api<T>(path: string, init: RequestInit = {}): Promise<T> {
  const method = init.method ?? "GET";
  const headers = new Headers(init.headers);
  if (init.body) {
    headers.set("Content-Type", "application/json");
  }
  if (!["GET", "HEAD", "OPTIONS"].includes(method.toUpperCase())) {
    const token = csrfToken();
    if (token) headers.set("X-XSRF-TOKEN", token);
  }
  const response = await fetch(path, {
    ...init,
    method,
    headers,
    credentials: "same-origin",
    cache: "no-store",
  });
  if (!response.ok) {
    let problem: ProblemDetails | null = null;
    try {
      problem = (await response.json()) as ProblemDetails;
    } catch {
      problem = null;
    }
    throw new ApiError(response.status, problem);
  }
  if (response.status === 204) {
    return undefined as T;
  }
  return (await response.json()) as T;
}

export async function* apiStream(
  path: string,
  init: RequestInit = {},
): AsyncGenerator<string> {
  const method = init.method ?? "GET";
  const headers = new Headers(init.headers);
  if (init.body) headers.set("Content-Type", "application/json");
  if (!["GET", "HEAD", "OPTIONS"].includes(method.toUpperCase())) {
    const token = csrfToken();
    if (token) headers.set("X-XSRF-TOKEN", token);
  }
  const response = await fetch(path, {
    ...init,
    method,
    headers,
    credentials: "same-origin",
    cache: "no-store",
  });
  if (!response.ok) {
    let problem: ProblemDetails | null = null;
    try {
      problem = (await response.json()) as ProblemDetails;
    } catch {
      problem = null;
    }
    throw new ApiError(response.status, problem);
  }
  if (!response.body) return;
  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  for (;;) {
    const { value, done } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    let idx: number;
    while ((idx = buffer.indexOf("\n")) >= 0) {
      const line = buffer.slice(0, idx).trim();
      buffer = buffer.slice(idx + 1);
      if (!line) continue;
      let parsed: { delta?: string; done?: boolean };
      try {
        parsed = JSON.parse(line);
      } catch {
        continue;
      }
      if (parsed.done) return;
      if (typeof parsed.delta === "string") yield parsed.delta;
    }
  }
}

export type ArticleDetail = {
  articleId: number;
  title: string | null;
  link: string | null;
  source: string | null;
  publishedAt: string | null;
};

export type QuizQuestion = {
  id: number;
  prompt: string;
  options: string[];
};

export type Quiz = {
  articleId: number;
  questions: QuizQuestion[];
};

export type MasteryLevel = "NEW" | "NEEDS_WORK" | "BUILDING" | "SOLID";

export type ReviewCard = {
  questionId: number;
  prompt: string;
  options: string[];
  sourceTitle: string | null;
  sourceUrl: string | null;
  articleId: number | null;
  dueAt: string;
  masteryLevel: MasteryLevel;
};

export type ReviewQueue = {
  dueCount: number;
  nextDueAt: string | null;
  cards: ReviewCard[];
};

export type PracticeQueue = {
  weakSpotCount: number;
  cards: ReviewCard[];
};

export type MemoryCategory = "preference" | "goal" | "constraint" | "learning";

export type MemorySource =
  | "manual"
  | "feedback"
  | "reading"
  | "chat"
  | "review"
  | "synthesis";

export type MemorySettings = {
  enabled: boolean;
  learnFromFeedback: boolean;
  learnFromReading: boolean;
  learnFromChat: boolean;
  learnFromReview: boolean;
  weeklyReflection: boolean;
};

export type MemoryItem = {
  id: number;
  category: MemoryCategory;
  content: string;
  source: MemorySource;
  createdAt: string;
  updatedAt: string;
  lastReinforcedAt: string | null;
};

export type MemoryView = {
  settings: MemorySettings;
  items: MemoryItem[];
  lastConsolidatedAt: string | null;
};

export type AnswerResult = {
  correct: boolean;
  correctIndex: number;
  explanation: string;
  sourceExcerpt: string | null;
  nextDueAt: string;
  masteryLevel: MasteryLevel;
};

export type LearningOverview = {
  dueCount: number;
  nextDueAt: string | null;
  weakSpotCount: number;
};

export type WeakArea = {
  articleId: number | null;
  title: string;
  masteryLevel: MasteryLevel;
  weakCount: number;
  questionCount: number;
};

export type MasteryCounts = {
  needsWork: number;
  building: number;
  solid: number;
};

export type RecallHealth = {
  weakSpotCount: number;
  counts: MasteryCounts;
  weakAreas: WeakArea[];
};

export type WeeklyTheme = {
  title: string;
  summary: string;
};

export type WeeklySynthesis = {
  headline: string;
  overview: string;
  themes: WeeklyTheme[];
  connections: string[];
  nextQuestion: string;
};

export type WeeklyView = {
  weekStart: string;
  state: "empty" | "ready" | "stale";
  sourceCount: number;
  articleCount: number;
  reviewCount: number;
  generatedAt: string | null;
  synthesis: WeeklySynthesis | null;
};

export type TrackItem = {
  id: number;
  articleId: number | null;
  title: string;
  link: string | null;
  source: string | null;
  completedAt: string | null;
  createdAt: string;
};

export type TrackDetail = {
  id: number;
  title: string;
  goal: string | null;
  items: TrackItem[];
  createdAt: string;
  updatedAt: string;
};

export type TrackSummary = {
  id: number;
  title: string;
  goal: string | null;
  itemCount: number;
  completedCount: number;
  nextItem: TrackItem | null;
  createdAt: string;
  updatedAt: string;
};

export type TrackSuggestion = {
  articleId: number;
  title: string;
  link: string | null;
  source: string | null;
  publishedAt: string;
  relevance: number;
  summary: string | null;
  reason: string;
};
