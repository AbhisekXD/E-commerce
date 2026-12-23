import type { NextRequest } from "next/server";
import { sameOrigin } from "@/shared/server/proxy";
import { getSession } from "@/shared/server/session";
import { auth, updateSession } from "~/auth";

const noStore = { "Cache-Control": "private, no-store" };

/** Who is signed in, for the header. The auth() wrapper below also stores refreshed tokens in the cookie. */
const read = async () => {
  const s = await getSession();
  const user = s && { subject: s.subject, name: s.name, email: s.email, roles: s.roles, tenant: s.tenant };
  return Response.json({ user }, { headers: noStore });
};

type Handler = (req: NextRequest, context: unknown) => Promise<Response>;
export async function GET(req: NextRequest, context: unknown) {
  // With settings read at request time, auth() gives a promise of the handler, whatever its types say.
  const handler = await (auth(read) as unknown as Promise<Handler>);
  return handler(req, context);
}

/** Fetches new tokens now, so a shop joined a moment ago is part of them. */
export async function POST(req: NextRequest) {
  if (!sameOrigin("POST", req.headers)) return new Response(null, { status: 403 });
  const updated = await updateSession({});
  return new Response(null, { status: updated ? 204 : 401, headers: noStore });
}
