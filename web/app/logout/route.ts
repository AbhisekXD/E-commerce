import type { NextRequest } from "next/server";
import { sameOrigin } from "@/shared/server/proxy";
import { storedTokens } from "@/shared/server/session";
import { endKeycloakSession } from "@/shared/server/tokens";
import { signOut } from "~/auth";

export async function POST(req: NextRequest) {
  if (!sameOrigin("POST", req.headers)) return new Response(null, { status: 403 });
  const tokens = await storedTokens(req.headers);
  if (tokens) await endKeycloakSession(tokens.refreshToken);
  await signOut({ redirect: false });
  return new Response(null, { status: 303, headers: { Location: "/", "Set-Cookie": "live_ticket=; Path=/live; Max-Age=0; HttpOnly; SameSite=Strict" } });
}
