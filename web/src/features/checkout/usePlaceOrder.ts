"use client";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { cartKey } from "@/features/cart";
import { ApiError } from "@/shared/api/errors";
import { http } from "@/shared/api/http";
import type { Order } from "@/shared/api/types";
import type { AddressOutput } from "./schema";

const KEY = "checkout-key";

/** One key per attempt: a double click, a refresh or a retry after a timeout all lead to the same order. */
export function attemptKey(): string {
  const key = sessionStorage.getItem(KEY) ?? crypto.randomUUID();
  sessionStorage.setItem(KEY, key);
  return key;
}
export const endAttempt = () => sessionStorage.removeItem(KEY);

const TRIES = 5;
const MAX_WAIT_SECONDS = 5;

/** The shop takes a limited number of checkouts at once. A 503 with Retry-After means "not started, ask again soon". */
async function whenThereIsRoom<T>(send: () => Promise<T>, onWait: () => void): Promise<T> {
  for (let n = 1; ; n++) {
    try {
      return await send();
    } catch (e) {
      const wait = e instanceof ApiError && e.status === 503 ? e.retryAfter : undefined;
      if (wait === undefined || n === TRIES) throw e;
      onWait();
      await new Promise((r) => setTimeout(r, Math.min(wait, MAX_WAIT_SECONDS) * 1000 + Math.random() * 400)); // jitter: not all at once
    }
  }
}

export function usePlaceOrder() {
  const qc = useQueryClient();
  const [queued, setQueued] = useState(false);
  const place = useMutation({
    mutationFn: (shippingAddress: AddressOutput) => {
      const headers = { "Idempotency-Key": attemptKey() }; // the same key for every try
      return whenThereIsRoom(() => http<Order>("/api/orders/checkout", { method: "POST", body: { shippingAddress }, headers, timeoutMs: 15_000 }), () => setQueued(true));
    },
    onSuccess: () => {
      endAttempt(); // the next checkout is a new order
      void qc.invalidateQueries({ queryKey: cartKey });
    },
    onError: (e) => {
      // After a timeout the order may exist, so only a clear "no" starts a new attempt.
      if (e instanceof ApiError && !e.retryable && e.code !== "UNAUTHORIZED" && e.code !== "RATE_LIMITED") endAttempt();
    },
    onSettled: () => setQueued(false),
  });
  return { place, queued };
}
