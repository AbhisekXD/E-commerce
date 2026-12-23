import { readFileSync } from "node:fs";
import { join } from "node:path";
import { defineConfig } from "@playwright/test";
import { testEnv } from "./tests/e2e/env";

/** A real login against the local Keycloak. Its client secret is the realm file's local-only default, or SHOP_WEB_CLIENT_SECRET. */
const realm = JSON.parse(readFileSync(join(__dirname, "../keycloak/shop-realm.json"), "utf8")) as { clients: { clientId: string; secret?: string }[] };
const localDefault = /:([^}]*)\}$/.exec(realm.clients.find((c) => c.clientId === "shop-web")?.secret ?? "")?.[1];

export default defineConfig({
  testDir: "tests/keycloak", outputDir: "test-results/keycloak", workers: 1, timeout: 60_000, reporter: [["list"]],
  use: { baseURL: "http://shop-a.localhost:3000", channel: "chrome" },
  webServer: [
    { command: "node tests/mock/server.mjs", url: "http://localhost:4010/health", reuseExistingServer: false },
    { command: "node scripts/start.mjs", url: "http://localhost:3000/api/health", reuseExistingServer: false, stderr: "pipe", stdout: "ignore",
      env: { ...testEnv, KEYCLOAK_ISSUER: "http://localhost:8180/realms/shop", KEYCLOAK_CLIENT_ID: "shop-web", KEYCLOAK_CLIENT_SECRET: process.env.SHOP_WEB_CLIENT_SECRET ?? localDefault ?? "" } },
  ],
});
