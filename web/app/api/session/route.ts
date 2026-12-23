import type { NextRequest } from "next/server";
import { sameOrigin } from "@/shared/server/proxy";
import { getSession } from "@/shared/server/session";
import { auth, updateSession } from "~/auth";

const noStore = { "Cache-Control": "private, no-store" };

/** Who is signed in, for the header. The auth() wrapper also stores refreshed tokens in the cookie. */
export const GET = auth(async () => {
  const s = await getSession();
  const user = s && { subject: s.subject, name: s.name, email: s.email, roles: s.roles, tenant: s.tenant };
  return Response.json({ user }, { headers: noStore });
}) as (req: NextRequest) => Promise<Response>;

/** Fetches new tokens now, so a shop joined a moment ago is part of them. */
export async function POST(req: NextRequest) {
  if (!sameOrigin("POST", req.headers)) return new Response(null, { status: 403 });
  const updated = await updateSession({});
  return new Response(null, { status: updated ? 204 : 401, headers: noStore });
}
