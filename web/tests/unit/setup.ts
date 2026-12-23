import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import { afterAll, afterEach, beforeAll, vi } from "vitest";
import { server } from "./server";

/** Server code is tested in plain Node, without jsdom. */
const inBrowser = typeof window !== "undefined";
export const push = vi.fn();
export const replace = vi.fn();
export const refresh = vi.fn();
const router = { push, replace, refresh };
vi.mock("next/navigation", () => ({
  useRouter: () => router, usePathname: () => "/", redirect: (to: string) => { throw new Error(`redirect:${to}`); }, notFound: () => { throw new Error("not-found"); },
}));

/** jsdom has no EventSource. Tests reach the open streams through FakeStream.all. */
export class FakeStream extends EventTarget {
  static all: FakeStream[] = [];
  onopen: (() => void) | null = null;
  onerror: (() => void) | null = null;
  closed = false;
  constructor(readonly url: string) { super(); FakeStream.all.push(this); }
  close() { this.closed = true; }
  send(data: unknown) { this.dispatchEvent(new MessageEvent("update", { data: typeof data === "string" ? data : JSON.stringify(data) })); }
}
vi.stubGlobal("EventSource", FakeStream);
vi.stubGlobal("ResizeObserver", class { observe() { /* layout is not tested here */ } unobserve() { /* same */ } disconnect() { /* same */ } });

// Browser code uses relative addresses; Node's fetch needs a full one.
const realFetch = globalThis.fetch;
beforeAll(() => {
  server.listen({ onUnhandledFrame: "error" });
  const patched = globalThis.fetch;
  globalThis.fetch = (input, init) => patched(
    inBrowser && typeof input === "string" && input.startsWith("/") ? new URL(input, location.origin) : input,
    // Vitest cannot read jsdom's File objects. The real upload is checked in the browser tests.
    init?.body instanceof Blob ? { ...init, body: "file" } : init,
  );
});
afterEach(() => {
  server.resetHandlers(); FakeStream.all = [];
  if (inBrowser) { cleanup(); sessionStorage.clear(); }
  push.mockReset(); replace.mockReset(); refresh.mockReset();
});
afterAll(() => { server.close(); globalThis.fetch = realFetch; });
