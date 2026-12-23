import "server-only";
import { getToken } from "next-auth/jwt";
import { headers } from "next/headers";
import { redirect } from "next/navigation";
import { cache } from "react";
import { serverEnv } from "@/shared/config/env";
import { freshTokens, identityOf, type Identity, type Tokens } from "./tokens";

export interface Session extends Identity { accessToken: string }

const COOKIES = ["__Secure-authjs.session-token", "authjs.session-token"] as const;
export const SESSION_COOKIES: readonly string[] = COOKIES;

export async function storedTokens(from: Headers): Promise<Tokens | null> {
  const cookie = from.get("cookie") ?? "";
  // A long session is split over several cookies: name.0, name.1
  const cookieName = COOKIES.find((n) => cookie.includes(`${n}=`) || cookie.includes(`${n}.0=`));
  if (!cookieName) return null;
  const jwt = await getToken({
    req: { headers: from }, secret: serverEnv().AUTH_SECRET, cookieName, salt: cookieName,
    secureCookie: cookieName.startsWith("__Secure-"),
  });
  if (!jwt?.accessToken || !jwt.refreshToken || !jwt.expiresAt) return null;
  return { accessToken: jwt.accessToken, refreshToken: jwt.refreshToken, expiresAt: jwt.expiresAt };
}

export async function sessionFrom(from: Headers): Promise<Session | null> {
  const stored = await storedTokens(from);
  const tokens = stored && (await freshTokens(stored));
  return tokens ? { ...identityOf(tokens.accessToken), accessToken: tokens.accessToken } : null;
}

export const getSession = cache(async () => sessionFrom(await headers()));

const loginUrl = (next: string) => `/login?next=${encodeURIComponent(next)}`;

async function requireSession(next: string): Promise<Session> {
  return (await getSession()) ?? redirect(loginUrl(next));
}

export type SellerArea = "orders" | "inventory" | "catalog";
const isSeller = (s: Session, area: SellerArea) =>
  s.roles.includes("SHOP_ADMIN") || (area !== "catalog" && s.roles.includes("SHOP_STAFF"));

/** Signed in and a member of this shop. A new account first joins the shop. */
export async function requireBuyer(shopId: string, next: string): Promise<Session> {
  const s = await requireSession(next);
  if (!s.tenant) redirect(`/join?next=${encodeURIComponent(next)}`);
  if (s.tenant !== shopId) redirect("/no-access");
  return s;
}

export async function requireSeller(shopId: string, next: string, area: SellerArea): Promise<Session> {
  const s = await requireSession(next);
  if (s.tenant !== shopId || !isSeller(s, area)) redirect("/no-access");
  return s;
}

export async function requirePlatform(next: string): Promise<Session> {
  const s = await requireSession(next);
  if (!s.roles.includes("PLATFORM_ADMIN")) redirect("/no-access");
  return s;
}
