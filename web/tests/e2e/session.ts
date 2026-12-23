import type { BrowserContext } from "@playwright/test";
import { encode } from "next-auth/jwt";
import { testEnv } from "./env";

export const SHOP_A = "11111111-1111-4111-8111-111111111111";
const people = {
  buyer: { roles: ["CUSTOMER"], tenant: SHOP_A, given_name: "Asha" },
  newcomer: { roles: ["CUSTOMER"], given_name: "Kiran" },
  owner: { roles: ["CUSTOMER", "SHOP_ADMIN"], tenant: SHOP_A, given_name: "Meera" },
  staff: { roles: ["SHOP_STAFF"], tenant: SHOP_A, given_name: "Dev" },
  platform: { roles: ["PLATFORM_ADMIN"], given_name: "Ops" },
};
export type Person = keyof typeof people;

const part = (o: object) => Buffer.from(JSON.stringify(o)).toString("base64url");

/** Puts the same encrypted cookie in the browser that a Keycloak login would leave. */
export async function signInAs(context: BrowserContext, who: Person, name: string = who) {
  const claims = { sub: `e2e-${name}`, email: `${name}@shop.test`, ...people[who] };
  const value = await encode({
    secret: testEnv.AUTH_SECRET, salt: "authjs.session-token", maxAge: 3600,
    token: { accessToken: `${part({ alg: "none" })}.${part(claims)}.x`, refreshToken: "none", expiresAt: Date.now() + 3_600_000 },
  });
  await context.addCookies([{ name: "authjs.session-token", value, domain: "shop-a.localhost", path: "/", httpOnly: true, sameSite: "Lax" }]);
}
