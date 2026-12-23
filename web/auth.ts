import NextAuth from "next-auth";
import type { JWT } from "next-auth/jwt";
import Keycloak from "next-auth/providers/keycloak";
import { serverEnv } from "@/shared/config/env";
import { freshTokens } from "@/shared/server/tokens";

const HOURS_10 = 60 * 60 * 10;

export const { handlers, auth, signIn, signOut, unstable_update: updateSession } = NextAuth(() => {
  const env = serverEnv();
  return {
    secret: env.AUTH_SECRET,
    // Shops live on many hosts. Keycloak's redirect list decides which of them may receive a login.
    trustHost: true,
    providers: [
      Keycloak({
        clientId: env.KEYCLOAK_CLIENT_ID, clientSecret: env.KEYCLOAK_CLIENT_SECRET, issuer: env.KEYCLOAK_ISSUER,
        checks: ["pkce", "state"],
      }),
    ],
    pages: { error: "/sign-in-problem" },
    session: { strategy: "jwt", maxAge: HOURS_10 },
    callbacks: {
      async jwt({ token, account, trigger }): Promise<JWT | null> {
        if (account?.access_token && account.refresh_token) {
          return {
            accessToken: account.access_token, refreshToken: account.refresh_token,
            expiresAt: (account.expires_at ?? 0) * 1000,
          };
        }
        const { accessToken, refreshToken, expiresAt } = token;
        if (!accessToken || !refreshToken || !expiresAt) return null;
        const next = await freshTokens({ accessToken, refreshToken, expiresAt }, trigger === "update");
        return next ? { ...token, ...next } : null;
      },
      // Nothing from the token is copied: the client never needs more than /api/session returns.
      session: ({ session }) => ({ expires: session.expires }),
    },
  };
});
