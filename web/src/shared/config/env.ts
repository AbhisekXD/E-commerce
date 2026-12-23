import "server-only";
import { z } from "zod";

const secret = z.string().min(32, "needs at least 32 characters");

const schema = z.object({
  API_INTERNAL_URL: z.url(),
  INTERNAL_API_TOKEN: z.string().min(1),
  AUTH_SECRET: secret,
  KEYCLOAK_ISSUER: z.url(),
  KEYCLOAK_CLIENT_ID: z.string().min(1),
  KEYCLOAK_CLIENT_SECRET: z.string().min(1),
  LIVE_TICKET_SECRET: secret,
  LIVE_INTERNAL_URL: z.url().optional(),
  REVALIDATE_SECRET: secret,
  MEDIA_ORIGIN: z.url(),
});

export type ServerEnv = z.infer<typeof schema>;

let cached: ServerEnv | undefined;

/** Read on first use, not at build time, so the image holds no configuration. */
export function serverEnv(): ServerEnv {
  if (cached) return cached;
  const parsed = schema.safeParse({ ...process.env, LIVE_INTERNAL_URL: process.env.LIVE_INTERNAL_URL || undefined });
  if (!parsed.success) {
    // Names and reasons only: values may be secrets.
    const problems = parsed.error.issues.map((i) => `${i.path.join(".")}: ${i.message}`).join("; ");
    throw new Error(`Configuration is incomplete. ${problems}`);
  }
  cached = parsed.data;
  return cached;
}
