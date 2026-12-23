import react from "@vitejs/plugin-react";
import { fileURLToPath } from "node:url";
import { defineConfig } from "vitest/config";

const here = (p: string) => fileURLToPath(new URL(p, import.meta.url));

export default defineConfig({
  plugins: [react()],
  resolve: { alias: { "@": here("./src"), "~": here("."), "server-only": here("./tests/unit/server-only.ts") } },
  test: {
    environment: "jsdom", environmentOptions: { jsdom: { url: "http://shop-a.localhost:3000/" } },
    include: ["tests/unit/**/*.test.{ts,tsx}"], setupFiles: ["tests/unit/setup.ts"], restoreMocks: true, maxWorkers: 3,
    coverage: {
      provider: "v8", include: ["src/**/*.{ts,tsx}"], reporter: ["text-summary", "text", "lcov"],
      // Types and re-exports have nothing to run. Page layout parts are covered by the browser tests.
      exclude: ["src/**/index.ts", "src/**/server.ts", "src/shared/api/types.ts", "src/features/shell/**"],
      thresholds: { lines: 80 },
    },
  },
});
