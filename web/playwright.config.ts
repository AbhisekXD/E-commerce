import { defineConfig } from "@playwright/test";
import { testEnv } from "./tests/e2e/env";

export default defineConfig({
  testDir: "tests/e2e",
  outputDir: "test-results",
  fullyParallel: false, workers: 2, retries: 0, timeout: 60_000,
  reporter: [["list"]],
  use: { baseURL: "http://shop-a.localhost:3000", channel: "chrome", trace: "retain-on-failure" },
  webServer: [
    { command: "node tests/mock/server.mjs", url: "http://localhost:4010/health", reuseExistingServer: false },
    { command: "node scripts/start.mjs", url: "http://localhost:3000/api/health", reuseExistingServer: false, env: testEnv, stdout: "ignore", stderr: "pipe" },
  ],
});
