// Runs the standalone build the way the container does: static files are copied next to server.js.
import { cpSync, existsSync } from "node:fs";
import { fileURLToPath } from "node:url";

const root = fileURLToPath(new URL("..", import.meta.url));
const out = `${root}/.next/standalone`;
if (!existsSync(`${out}/server.js`)) throw new Error("Run `npm run build` first");
cpSync(`${root}/.next/static`, `${out}/.next/static`, { recursive: true });
if (existsSync(`${root}/public`)) cpSync(`${root}/public`, `${out}/public`, { recursive: true });
if (existsSync(`${root}/.env.local`)) process.loadEnvFile(`${root}/.env.local`);
process.env.PORT ??= "3000";
process.env.HOSTNAME = process.env.BIND_ADDRESS ?? "0.0.0.0";
await import(new URL("../.next/standalone/server.js", import.meta.url).href);
