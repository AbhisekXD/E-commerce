"use client";
import { useEffect, useRef, useState } from "react";
import { connect, type LiveMessage } from "./connect";

function useStream(url: string | null, onMessage: (m: LiveMessage) => void, withTicket: boolean): boolean {
  const [open, setOpen] = useState(false);
  const handler = useRef(onMessage);
  useEffect(() => { handler.current = onMessage; });
  useEffect(() => {
    if (!url) return;
    // Versions only grow; an older message that arrives late must not win.
    const seen = new Map<string, number>();
    return connect(url, {
      onState: setOpen,
      onMessage: (m) => {
        const key = `${m.type}:${m.id}`;
        if (m.version < (seen.get(key) ?? 0)) return;
        seen.set(key, m.version);
        handler.current(m);
      },
      ...(withTicket && {
        prepare: async () => {
          const res = await fetch("/api/live/ticket", { method: "POST" });
          if (res.status === 401) return false;
          if (!res.ok) throw new Error("No live ticket");
          return true;
        },
      }),
    });
  }, [url, withTicket]);
  return open;
}

/** Returns whether the stream is open, so callers know when to poll instead. */
export const useProductStream = (shopId: string, productId: number, onMessage: (m: LiveMessage) => void) =>
  useStream(`/live/products/${productId}?tenant=${encodeURIComponent(shopId)}`, onMessage, false);

export const useMyStream = (kind: "orders" | "notifications", enabled: boolean, onMessage: (m: LiveMessage) => void) =>
  useStream(enabled ? `/live/me/${kind}` : null, onMessage, true);
