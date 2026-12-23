import { z } from "zod";

const message = z.object({
  type: z.enum(["stock", "order", "notification"]),
  id: z.coerce.number(),
  data: z.record(z.string(), z.unknown()),
  version: z.number().catch(0),
});
export type LiveMessage = z.infer<typeof message>;

export function parseMessage(raw: string): LiveMessage | null {
  try {
    const m = message.safeParse(JSON.parse(raw));
    return m.success ? m.data : null;
  } catch {
    return null;
  }
}

interface Options {
  onMessage: (m: LiveMessage) => void;
  /** False means: fall back to asking the API now and then. */
  onState: (open: boolean) => void;
  /** Runs before every connection, for example to get a new ticket. Resolving to false stops for good. */
  prepare?: () => Promise<boolean>;
}

/** One event stream with backoff. Closed while the tab is hidden, so idle tabs cost the server nothing. */
export function connect(url: string, { onMessage, onState, prepare }: Options): () => void {
  let source: EventSource | null = null;
  let attempt = 0;
  let stopped = false;
  let generation = 0;
  let timer: ReturnType<typeof setTimeout> | undefined;

  const close = () => {
    generation++;
    clearTimeout(timer);
    source?.close();
    source = null;
    onState(false);
  };
  const retry = () => {
    const delay = Math.min(30_000, 1000 * 2 ** attempt++) + Math.random() * 500; // jitter avoids reconnect storms
    timer = setTimeout(() => void open(), delay);
  };
  const open = async () => {
    if (stopped || document.hidden) return;
    const mine = ++generation;
    if (prepare) {
      const ready = await prepare().catch(() => null);
      if (mine !== generation) return;
      if (ready === false) { stopped = true; return; }
      if (ready === null) { retry(); return; }
    }
    source = new EventSource(url);
    source.onopen = () => { attempt = 0; onState(true); };
    source.addEventListener("update", (e: MessageEvent<string>) => {
      const m = parseMessage(e.data);
      if (m) onMessage(m);
    });
    source.onerror = () => { close(); retry(); };
  };
  const onVisibility = () => { close(); if (!document.hidden) void open(); };

  document.addEventListener("visibilitychange", onVisibility);
  void open();
  return () => { stopped = true; document.removeEventListener("visibilitychange", onVisibility); close(); };
}
