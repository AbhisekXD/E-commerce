import type { NextRequest } from "next/server";
import { serverEnv } from "@/shared/config/env";
import { sameOrigin } from "@/shared/server/proxy";
import { sessionFrom } from "@/shared/server/session";
import { LIVE_TICKET_SECONDS, signLiveTicket } from "@/shared/server/signatures";

export async function POST(req: NextRequest) {
  if (!sameOrigin("POST", req.headers)) return new Response(null, { status: 403 });
  const session = await sessionFrom(req.headers);
  if (!session?.tenant) return new Response(null, { status: 401 });
  const ticket = await signLiveTicket(session.subject, session.tenant, serverEnv().LIVE_TICKET_SECRET);
  const secure = req.headers.get("x-forwarded-proto") === "https" ? "; Secure" : "";
  return new Response(null, {
    status: 204,
    headers: {
      "Set-Cookie": `live_ticket=${ticket}; Path=/live; Max-Age=${LIVE_TICKET_SECONDS}; HttpOnly; SameSite=Strict${secure}`,
      "Cache-Control": "no-store",
    },
  });
}
