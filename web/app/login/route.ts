import type { NextRequest } from "next/server";
import { safeRedirect } from "@/shared/lib/url";
import { signIn } from "~/auth";

export async function GET(req: NextRequest) {
  await signIn("keycloak", { redirectTo: safeRedirect(req.nextUrl.searchParams.get("next")) });
}
