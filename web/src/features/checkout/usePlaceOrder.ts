"use client";
import { useMutation, useQueryClient } from "@tanstack/react-query";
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

export function usePlaceOrder() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (shippingAddress: AddressOutput) =>
      http<Order>("/api/orders/checkout", { method: "POST", body: { shippingAddress }, headers: { "Idempotency-Key": attemptKey() }, timeoutMs: 15_000 }),
    onSuccess: (order) => {
      endAttempt(); // the next checkout is a new order
      qc.setQueryData(["orders", order.id], order);
      void qc.invalidateQueries({ queryKey: cartKey });
    },
    onError: (e) => {
      // After a timeout the order may exist, so only a clear "no" starts a new attempt.
      if (e instanceof ApiError && !e.retryable && e.code !== "UNAUTHORIZED" && e.code !== "RATE_LIMITED") endAttempt();
    },
  });
}
