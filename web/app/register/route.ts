import type { NextRequest } from "next/server";
import { safeRedirect } from "@/shared/lib/url";
import { signIn } from "~/auth";

export async function GET(req: NextRequest) {
  const next = safeRedirect(req.nextUrl.searchParams.get("next"));
  await signIn("keycloak", { redirectTo: `/join?next=${encodeURIComponent(next)}` }, { prompt: "create" });
}
