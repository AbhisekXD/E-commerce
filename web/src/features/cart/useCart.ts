"use client";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef } from "react";
import { isBuyer, useUser } from "@/features/auth";
import { ApiError, errorText } from "@/shared/api/errors";
import { http } from "@/shared/api/http";
import type { Cart, CartLine } from "@/shared/api/types";
import { toast } from "@/shared/ui";

export const cartKey = ["cart"] as const;
export const MAX_QUANTITY = 10;
const PENDING_ADD = "pending-add";

export interface NewItem { variantId: number; quantity: number }

export function totals(lines: CartLine[]): Pick<Cart, "lines" | "subtotal" | "itemCount"> {
  // Paise are summed as whole numbers, so 0.1 + 0.2 stays 0.3.
  const paise = lines.reduce((sum, l) => sum + Math.round(l.unitPrice * 100) * l.quantity, 0);
  return { lines, subtotal: paise / 100, itemCount: lines.reduce((n, l) => n + l.quantity, 0) };
}

export function withQuantity(cart: Cart, variantId: number, quantity: number): Cart {
  const lines = cart.lines
    .map((l) => (l.variantId === variantId ? { ...l, quantity, lineTotal: Math.round(l.unitPrice * 100) * quantity / 100 } : l))
    .filter((l) => l.quantity > 0);
  return { ...cart, ...totals(lines) };
}

export function useCart() {
  const user = useUser();
  return useQuery({ queryKey: cartKey, queryFn: () => http<Cart>("/api/cart"), enabled: isBuyer(user), staleTime: 10_000, meta: { quiet: true } });
}

/** A visitor signs in or joins first; what they wanted to add is kept in this tab and added when they return. */
function addAfter(path: "/login" | "/join", item: NewItem) {
  sessionStorage.setItem(PENDING_ADD, JSON.stringify(item));
  window.location.assign(`${path}?next=${encodeURIComponent(location.pathname + location.search)}`);
}

export function useAddToCart() {
  const qc = useQueryClient();
  const user = useUser();
  return useMutation({
    mutationFn: (item: NewItem) => http<Cart>("/api/cart/items", { method: "POST", body: item }),
    onSuccess: (cart) => {
      qc.setQueryData(cartKey, cart);
      toast.ok("Added to cart", { href: "/cart", label: "View cart" });
    },
    onError: (e, item) => {
      if (e instanceof ApiError && e.code === "UNAUTHORIZED") addAfter("/login", item);
      else if (e instanceof ApiError && e.code === "FORBIDDEN" && user && !user.tenant) addAfter("/join", item);
      else if (e instanceof ApiError && e.code === "INSUFFICIENT_STOCK") toast.error("Sorry, that just sold out.");
      else toast.error(errorText(e));
    },
  });
}

export function useAddAfterSignIn() {
  const user = useUser();
  const { mutate } = useAddToCart();
  const ready = isBuyer(user);
  useEffect(() => {
    if (!ready) return;
    const raw = sessionStorage.getItem(PENDING_ADD);
    if (!raw) return;
    sessionStorage.removeItem(PENDING_ADD);
    mutate(JSON.parse(raw) as NewItem);
  }, [ready, mutate]);
}

/** Tapping + five times sends one request. The screen follows every tap. */
export function useSetQuantity(delayMs = 300) {
  const qc = useQueryClient();
  const timers = useRef(new Map<number, ReturnType<typeof setTimeout>>());
  const settle = async () => {
    if (timers.current.size === 0) await qc.invalidateQueries({ queryKey: cartKey });
  };
  const send = async (variantId: number, quantity: number, retry = true): Promise<void> => {
    const version = qc.getQueryData<Cart>(cartKey)?.version ?? 0;
    try {
      const cart = quantity === 0
        ? await http<Cart>(`/api/cart/items/${variantId}`, { method: "DELETE" })
        : await http<Cart>(`/api/cart/items/${variantId}`, { method: "PATCH", body: { quantity, version } });
      if (timers.current.size === 0) qc.setQueryData(cartKey, cart);
      else qc.setQueryData<Cart>(cartKey, (c) => c && { ...c, version: cart.version });
    } catch (e) {
      if (retry && e instanceof ApiError && e.code === "CONCURRENT_MODIFICATION") {
        // The cart changed in another tab: read it again, then apply this change once more.
        qc.setQueryData(cartKey, await http<Cart>("/api/cart"));
        return send(variantId, quantity, false);
      }
      toast.error(errorText(e));
      await settle();
    }
  };
  const set = (variantId: number, quantity: number) => {
    void qc.cancelQueries({ queryKey: cartKey });
    qc.setQueryData<Cart>(cartKey, (c) => c && withQuantity(c, variantId, quantity));
    clearTimeout(timers.current.get(variantId));
    timers.current.set(variantId, setTimeout(() => {
      timers.current.delete(variantId);
      void send(variantId, quantity).catch((e: unknown) => toast.error(errorText(e)));
    }, delayMs));
  };
  return set;
}
