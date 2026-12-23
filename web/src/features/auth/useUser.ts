"use client";
import { useQuery } from "@tanstack/react-query";
import { request } from "@/shared/api/request";

export interface User { subject: string; name: string | null; email: string | null; roles: string[]; tenant: string | null }

/** Shorter than the access token's 5 minutes, so the cookie always holds a usable refresh token. */
const KEEP_ALIVE_MS = 4 * 60_000;

/** `undefined` while unknown, `null` for a visitor. Public pages are cached for everyone, so this is asked for in the browser. */
export function useUser(): User | null | undefined {
  return useQuery({
    queryKey: ["session"],
    queryFn: () => request<{ user: User | null }>("/api/session").then((r) => r.user),
    staleTime: KEEP_ALIVE_MS,
    refetchInterval: (q) => (q.state.data ? KEEP_ALIVE_MS : false),
    meta: { quiet: true },
  }).data;
}

export const isBuyer = (u: User | null | undefined): u is User => !!u?.tenant && u.roles.includes("CUSTOMER");
export const sellerRole = (u: User | null | undefined) =>
  !u?.tenant ? null : u.roles.includes("SHOP_ADMIN") ? "admin" : u.roles.includes("SHOP_STAFF") ? "staff" : null;
export const isPlatformAdmin = (u: User | null | undefined) => !!u?.roles.includes("PLATFORM_ADMIN");
