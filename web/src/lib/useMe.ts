"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { api, ApiError, type Me } from "./api";

export function useMe(requireOnboarded = false) {
  const router = useRouter();
  const [me, setMe] = useState<Me | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    api<Me>("/api/me")
      .then((value) => {
        if (!active) return;
        if (requireOnboarded && !value.onboarded) {
          router.replace("/onboarding");
          return;
        }
        setMe(value);
      })
      .catch((cause: unknown) => {
        if (!active) return;
        if (cause instanceof ApiError && cause.status === 401) {
          router.replace("/login");
          return;
        }
        setError(cause instanceof Error ? cause.message : "Could not load your account");
      });
    return () => {
      active = false;
    };
  }, [requireOnboarded, router]);

  return { me, error };
}
