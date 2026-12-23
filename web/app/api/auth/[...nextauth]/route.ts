import { NextRequest } from "next/server";
import { handlers } from "~/auth";

/** Next.js reports its own address in req.url; the login must return to the host the visitor used. */
function onVisitorHost(req: NextRequest): NextRequest {
  const host = req.headers.get("host");
  if (!host) return req;
  const proto = req.headers.get("x-forwarded-proto")?.split(",")[0] ?? req.nextUrl.protocol.replace(":", "");
  return new NextRequest(new URL(req.nextUrl.pathname + req.nextUrl.search, `${proto}://${host}`), req);
}

export const GET = (req: NextRequest) => handlers.GET(onVisitorHost(req));
export const POST = (req: NextRequest) => handlers.POST(onVisitorHost(req));
