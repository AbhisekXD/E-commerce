import dns from "node:dns";

// Browsers know that *.localhost is this machine. Node on Windows does not.
const lookup = dns.promises.lookup;
dns.promises.lookup = ((host: string, options: object) => lookup(host.endsWith(".localhost") ? "127.0.0.1" : host, options as { all: true })) as typeof lookup;

/** Made-up values for the test run only. They open nothing outside it. */
const testSecret = "e2e-only-not-a-secret-".repeat(2);
export const testEnv = {
  API_INTERNAL_URL: "http://localhost:4010", LIVE_INTERNAL_URL: "http://localhost:4010", MEDIA_ORIGIN: "http://localhost:4010",
  INTERNAL_API_TOKEN: "e2e", AUTH_SECRET: testSecret, LIVE_TICKET_SECRET: testSecret, REVALIDATE_SECRET: testSecret,
  KEYCLOAK_ISSUER: "http://localhost:4011/realms/none", KEYCLOAK_CLIENT_ID: "e2e", KEYCLOAK_CLIENT_SECRET: "e2e",
};
