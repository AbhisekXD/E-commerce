import "server-only";
import { decodeJwt } from "jose";
import { serverEnv } from "@/shared/config/env";

export interface Tokens { accessToken: string; refreshToken: string; expiresAt: number }
export interface Identity { subject: string; email: string | null; name: string | null; roles: string[]; tenant: string | null }

const EARLY_MS = 30_000;
const MAX_ENTRIES = 5_000;
/** Page renders cannot store cookies, so parallel requests with the same old token share one refresh. */
const refreshed = new Map<string, Promise<Tokens | null>>();

/** Reads claims only. The API verifies the signature on every call; Auth.js got the token straight from Keycloak. */
export function identityOf(accessToken: string): Identity {
  const c = decodeJwt(accessToken);
  const text = (v: unknown) => (typeof v === "string" && v ? v : null);
  return {
    subject: c.sub ?? "",
    email: text(c.email),
    name: text(c.name) ?? text(c.given_name),
    roles: Array.isArray(c.roles) ? c.roles.filter((r): r is string => typeof r === "string") : [],
    tenant: text(c.tenant),
  };
}

export const isFresh = (t: Tokens) => Date.now() < t.expiresAt - EARLY_MS;

async function callKeycloak(refreshToken: string): Promise<Tokens | null> {
  const env = serverEnv();
  const res = await fetch(`${env.KEYCLOAK_ISSUER}/protocol/openid-connect/token`, {
    method: "POST",
    cache: "no-store",
    signal: AbortSignal.timeout(8_000),
    body: new URLSearchParams({
      grant_type: "refresh_token", refresh_token: refreshToken,
      client_id: env.KEYCLOAK_CLIENT_ID, client_secret: env.KEYCLOAK_CLIENT_SECRET,
    }),
  }).catch(() => null);
  if (!res?.ok) return null;
  const b = (await res.json()) as { access_token: string; refresh_token?: string; expires_in: number };
  return { accessToken: b.access_token, refreshToken: b.refresh_token ?? refreshToken, expiresAt: Date.now() + b.expires_in * 1000 };
}

/** Null means the login is over and the person has to sign in again. */
export async function freshTokens(current: Tokens, force = false): Promise<Tokens | null> {
  if (!force && isFresh(current)) return current;
  const key = current.refreshToken;
  const known = force ? undefined : refreshed.get(key);
  if (known) {
    const t = await known;
    if (t && isFresh(t)) return t;
  }
  const pending = callKeycloak(key);
  if (refreshed.size >= MAX_ENTRIES) refreshed.delete(refreshed.keys().next().value ?? "");
  refreshed.set(key, pending);
  const result = await pending;
  if (!result) refreshed.delete(key);
  return result;
}

/** Ends the Keycloak session as well, otherwise the next sign-in would skip the password. */
export async function endKeycloakSession(refreshToken: string): Promise<void> {
  const env = serverEnv();
  await fetch(`${env.KEYCLOAK_ISSUER}/protocol/openid-connect/logout`, {
    method: "POST",
    signal: AbortSignal.timeout(5_000),
    body: new URLSearchParams({ refresh_token: refreshToken, client_id: env.KEYCLOAK_CLIENT_ID, client_secret: env.KEYCLOAK_CLIENT_SECRET }),
  }).catch(() => console.warn("Keycloak session could not be ended"));
}
