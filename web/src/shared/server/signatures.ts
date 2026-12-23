import "server-only";
import { createHmac, timingSafeEqual } from "node:crypto";
import { SignJWT } from "jose";

export function validSignature(body: string, signature: string | null, secret: string): boolean {
  if (!signature || !/^[0-9a-f]{64}$/i.test(signature)) return false;
  const expected = createHmac("sha256", secret).update(body, "utf8").digest();
  return timingSafeEqual(expected, Buffer.from(signature, "hex"));
}

export const LIVE_TICKET_SECONDS = 120;

/** EventSource cannot send a bearer token, so shop-realtime accepts this short-lived ticket instead. */
export function signLiveTicket(subject: string, tenant: string, secret: string): Promise<string> {
  return new SignJWT({ tenant })
    .setProtectedHeader({ alg: "HS256" })
    .setSubject(subject).setAudience("shop-live").setIssuedAt().setExpirationTime(`${LIVE_TICKET_SECONDS}s`)
    .sign(new TextEncoder().encode(secret));
}
