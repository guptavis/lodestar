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
