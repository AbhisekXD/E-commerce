/** Fails the start, not a customer's page, when configuration is missing. */
export async function register() {
  if (process.env.NEXT_RUNTIME === "nodejs") {
    const { serverEnv } = await import("@/shared/config/env");
    serverEnv();
  }
}
