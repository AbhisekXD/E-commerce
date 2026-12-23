import { revalidateTag } from "next/cache";
import type { NextRequest } from "next/server";
import type { ErrorCode } from "@/shared/api/errors";
import { serverEnv } from "@/shared/config/env";
import { shopHeaders, shopTag } from "@/shared/server/api";
import { changesCatalog, proxiedPath, sameOrigin } from "@/shared/server/proxy";
import { sessionFrom } from "@/shared/server/session";
import { shopForHost } from "@/shared/server/tenant";

export const dynamic = "force-dynamic";
const MAX_BODY = 256 * 1024;
const PASS_ON = ["idempotency-key", "x-forwarded-for", "traceparent"];

const fail = (status: number, code: ErrorCode, message: string) =>
  Response.json({ status, code, message }, { status, headers: { "Cache-Control": "no-store" } });

async function forward(req: NextRequest, { params }: { params: Promise<{ path: string[] }> }) {
  if (!sameOrigin(req.method, req.headers)) return fail(403, "FORBIDDEN", "This request came from another site");
  const path = proxiedPath((await params).path);
  if (!path) return fail(404, "RESOURCE_NOT_FOUND", "Not found");
  const body = ["GET", "HEAD"].includes(req.method) ? null : await req.text();
  if (body && body.length > MAX_BODY) return fail(413, "VALIDATION_FAILED", "The request is too large");

  try {
    const [shop, session] = await Promise.all([shopForHost(req.headers.get("host")), sessionFrom(req.headers)]);
    const headers = new Headers(shopHeaders(shop?.id ?? null));
    headers.set("Accept", "application/json");
    if (session) headers.set("Authorization", `Bearer ${session.accessToken}`);
    if (body) headers.set("Content-Type", "application/json");
    for (const name of PASS_ON) {
      const value = req.headers.get(name);
      if (value) headers.set(name, value);
    }
    const res = await fetch(serverEnv().API_INTERNAL_URL + path + req.nextUrl.search, {
      method: req.method, headers, cache: "no-store", redirect: "manual", signal: AbortSignal.timeout(15_000), ...(body && { body }),
    });
    // The seller must see their own change in the shop at once, not when the cached product data runs out.
    if (res.ok && shop && changesCatalog(req.method, path)) revalidateTag(shopTag(shop.id, "catalog"));
    const out = new Headers({ "Cache-Control": "private, no-store" });
    for (const name of ["content-type", "retry-after"]) {
      const value = res.headers.get(name);
      if (value) out.set(name, value);
    }
    return new Response(res.status === 204 ? null : res.body, { status: res.status, headers: out });
  } catch {
    return fail(503, "SERVICE_UNAVAILABLE", "The shop is not reachable right now");
  }
}

export { forward as GET, forward as POST, forward as PUT, forward as PATCH, forward as DELETE };
