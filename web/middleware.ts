import { NextResponse, type NextRequest } from "next/server";
import { serverEnv } from "@/shared/config/env";
import { SESSION_COOKIES } from "@/shared/server/session";
import { shopForHost } from "@/shared/server/tenant";

/** Paths that do not belong to one shop. */
const GLOBAL = /^\/(platform|login|register|logout|no-access|sign-in-problem)(\/|$)/;
const PROTECTED = /^\/(account|checkout|wishlist|join|seller|platform)(\/|$)/;
const PRIVATE = /^\/(account|checkout|wishlist|join|seller|platform|cart)(\/|$)/;

function contentSecurityPolicy(): string {
  const { MEDIA_ORIGIN } = serverEnv();
  const media = new URL(MEDIA_ORIGIN).origin;
  const dev = process.env.NODE_ENV === "development" ? " 'unsafe-eval'" : "";
  return [
    "default-src 'self'",
    // Shop pages may be cached for everyone, so a per-request nonce is not possible.
    `script-src 'self' 'unsafe-inline'${dev} https://checkout.razorpay.com`,
    "style-src 'self' 'unsafe-inline'",
    `img-src 'self' data: blob: ${media}`,
    "font-src 'self'",
    `connect-src 'self' ${media} https://api.razorpay.com https://lumberjack.razorpay.com`,
    "frame-src https://api.razorpay.com https://checkout.razorpay.com",
    "frame-ancestors 'none'", "base-uri 'self'", "form-action 'self'", "object-src 'none'",
  ].join("; ");
}

function secured(res: NextResponse, req: NextRequest): NextResponse {
  const h = res.headers;
  h.set("Content-Security-Policy", contentSecurityPolicy());
  h.set("X-Content-Type-Options", "nosniff");
  h.set("Referrer-Policy", "strict-origin-when-cross-origin");
  h.set("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
  if (req.headers.get("x-forwarded-proto") === "https") h.set("Strict-Transport-Security", "max-age=63072000; includeSubDomains");
  if (PRIVATE.test(req.nextUrl.pathname)) h.set("Cache-Control", "private, no-store");
  return res;
}

export async function middleware(req: NextRequest) {
  const { pathname, search } = req.nextUrl;

  if (pathname.startsWith("/live/")) {
    const live = serverEnv().LIVE_INTERNAL_URL;
    return live ? NextResponse.rewrite(new URL(pathname + search, live)) : new NextResponse(null, { status: 404 });
  }

  const signedIn = req.cookies.getAll().some((c) => SESSION_COOKIES.some((n) => c.name === n || c.name === `${n}.0`));
  if (PROTECTED.test(pathname) && !signedIn) {
    // Next.js knows only its own address, so the visitor's host is put back.
    const proto = req.headers.get("x-forwarded-proto")?.split(",")[0] ?? "http";
    const login = new URL("/login", `${proto}://${req.headers.get("host") ?? req.nextUrl.host}`);
    login.searchParams.set("next", pathname + search);
    return secured(NextResponse.redirect(login), req);
  }
  if (GLOBAL.test(pathname)) return secured(NextResponse.next(), req);

  const to = (path: string, status?: number) => {
    const url = req.nextUrl.clone();
    url.pathname = path;
    return secured(NextResponse.rewrite(url, status ? { status } : undefined), req);
  };
  try {
    const shop = await shopForHost(req.headers.get("host"));
    // The shop id becomes part of the path, so a cached page can never be served to another shop.
    return shop ? to(`/${shop.id}${pathname === "/" ? "" : pathname}`) : to("/shop-not-found", 404);
  } catch {
    return to("/unavailable", 503);
  }
}

export const config = {
  runtime: "nodejs",
  matcher: ["/((?!api/|_next/|favicon.ico|icon.svg|robots.txt).*)"],
};
