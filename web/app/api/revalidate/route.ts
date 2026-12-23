import { revalidateTag } from "next/cache";
import { z } from "zod";
import { serverEnv } from "@/shared/config/env";
import { shopTag } from "@/shared/server/api";
import { validSignature } from "@/shared/server/signatures";

const body = z.object({ tenantId: z.uuid(), slug: z.string().min(1).max(200).optional() });

/** Called by the API after a product change. x-signature: hex HMAC-SHA256 of the raw body. */
export async function POST(req: Request) {
  const raw = await req.text();
  if (!validSignature(raw, req.headers.get("x-signature"), serverEnv().REVALIDATE_SECRET)) return new Response(null, { status: 401 });
  let json: unknown;
  try { json = JSON.parse(raw); } catch { return new Response(null, { status: 400 }); }
  const parsed = body.safeParse(json);
  if (!parsed.success) return new Response(null, { status: 400 });
  const { tenantId, slug } = parsed.data;
  if (slug) revalidateTag(shopTag(tenantId, `product:${slug}`));
  for (const tag of ["products", "categories", "shop"]) revalidateTag(shopTag(tenantId, tag));
  return Response.json({ revalidated: true });
}
