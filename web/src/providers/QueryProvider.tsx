"use client";
import { MutationCache, QueryCache, QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useState, type ReactNode } from "react";
import { ApiError, errorText } from "@/shared/api/errors";
import { toast } from "@/shared/ui";

export const loginHref = () => `/login?next=${encodeURIComponent(location.pathname + location.search)}`;

function handleGlobal(error: unknown) {
  if (error instanceof ApiError) {
    if (error.code === "UNAUTHORIZED") { window.location.assign(loginHref()); return; }
    if (error.code === "VALIDATION_FAILED" && error.fieldErrors.length > 0) return; // the form shows these next to its fields
  }
  toast.error(errorText(error));
}

export function QueryProvider({ children }: { children: ReactNode }) {
  const [client] = useState(() => new QueryClient({
    // A page that shows its own error state marks the query as quiet.
    queryCache: new QueryCache({ onError: (e, q) => { if (!q.meta?.quiet) handleGlobal(e); } }),
    mutationCache: new MutationCache({ onError: (e, _v, _c, m) => { if (!m.options.onError) handleGlobal(e); } }),
    defaultOptions: {
      queries: {
        staleTime: 30_000, gcTime: 5 * 60_000, refetchOnWindowFocus: false,
        retry: (count, e) => e instanceof ApiError && e.retryable && count < 2,
        retryDelay: (n) => Math.min(1000 * 2 ** n, 4000),
      },
      // A write is never repeated on its own. Checkout uses an idempotency key for a manual retry.
      mutations: { retry: false },
    },
  }));
  return <QueryClientProvider client={client}>{children}</QueryClientProvider>;
}
