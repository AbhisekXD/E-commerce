import "server-only";
import { request } from "../api/request";
import { ApiError } from "../api/errors";
import type { Shop } from "../api/types";
import { serverEnv } from "@/shared/config/env";

const TTL_MS = 60_000;
const MISS_TTL_MS = 10_000;
const MAX_HOSTS = 1_000;
const hosts = new Map<string, { shop: Shop | null; until: number }>();

/** "shop-a.localhost:3000" becomes "shop-a.localhost". Anything that is not a host name becomes null. */
export function hostName(raw: string | null): string | null {
  const host = raw?.toLowerCase().replace(/:\d{1,5}$/, "") ?? "";
  return /^[a-z0-9]([a-z0-9.-]{0,251}[a-z0-9])?$/.test(host) ? host : null;
}

/** Null when no active shop uses this host. Throws when the API cannot answer. */
export async function shopForHost(rawHost: string | null): Promise<Shop | null> {
  const host = hostName(rawHost);
  if (!host) return null;
  const hit = hosts.get(host);
  if (hit && hit.until > Date.now()) return hit.shop;

  const env = serverEnv();
  let shop: Shop | null;
  try {
    shop = await request<Shop>(`${env.API_INTERNAL_URL}/api/internal/shops?host=${encodeURIComponent(host)}`, {
      cache: "no-store", timeoutMs: 5_000, headers: { "X-Internal-Token": env.INTERNAL_API_TOKEN },
    });
  } catch (e) {
    if (e instanceof ApiError && e.code === "RESOURCE_NOT_FOUND") shop = null;
    else if (hit) shop = hit.shop; // a short API outage must not take known shops down
    else throw e;
  }
  if (hosts.size >= MAX_HOSTS) hosts.delete(hosts.keys().next().value ?? "");
  hosts.set(host, { shop, until: Date.now() + (shop ? TTL_MS : MISS_TTL_MS) });
  return shop;
}
