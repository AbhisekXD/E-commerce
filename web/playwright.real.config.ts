import { readFileSync } from "node:fs";
import { join } from "node:path";
import { defineConfig } from "@playwright/test";

/**
 * Checks against the running stack: API, realtime, Keycloak and storage. It writes test orders, a product and a shop.
 * Secrets come from the environment (see README); the login client's secret falls back to the realm file's local-only default.
 */
const realm = JSON.parse(readFileSync(join(__dirname, "../keycloak/shop-realm.json"), "utf8")) as { clients: { clientId: string; secret?: string }[] };
const localDefault = /:([^}]*)\}$/.exec(realm.clients.find((c) => c.clientId === "shop-web")?.secret ?? "")?.[1];

export default defineConfig({
  testDir: "tests/real", outputDir: "test-results/real", workers: 1, timeout: 300_000, reporter: [["list"]],
  expect: { timeout: 15_000 },
  use: { baseURL: "http://shop-a.localhost:3000", channel: "chrome", viewport: { width: 1280, height: 900 } },
  webServer: {
    command: "node scripts/start.mjs", url: "http://localhost:3000/api/health", reuseExistingServer: !process.env.CI, stderr: "pipe", stdout: "ignore",
    env: {
      API_INTERNAL_URL: process.env.API_INTERNAL_URL ?? "http://localhost:8080", LIVE_INTERNAL_URL: "http://localhost:8090", MEDIA_ORIGIN: "http://localhost:9000",
      KEYCLOAK_ISSUER: "http://localhost:8180/realms/shop", KEYCLOAK_CLIENT_ID: "shop-web",
      KEYCLOAK_CLIENT_SECRET: process.env.SHOP_WEB_CLIENT_SECRET ?? localDefault ?? "",
    },
  },
});
