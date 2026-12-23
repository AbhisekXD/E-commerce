"use client";
import { CircleAlert, CircleCheck, X } from "lucide-react";
import { useEffect, useSyncExternalStore } from "react";
import { cx } from "../lib/cx";

export interface ToastMessage { id: number; tone: "ok" | "danger"; text: string; link?: { href: string; label: string } }

let messages: ToastMessage[] = [];
let nextId = 1;
const listeners = new Set<() => void>();
const none: ToastMessage[] = [];
const set = (next: ToastMessage[]) => { messages = next; listeners.forEach((l) => l()); };

export const dismiss = (id: number) => set(messages.filter((m) => m.id !== id));
const show = (tone: ToastMessage["tone"]) => (text: string, link?: ToastMessage["link"]) =>
  set([...messages.filter((m) => m.text !== text).slice(-2), { id: nextId++, tone, text, ...(link && { link }) }]);
export const toast = { ok: show("ok"), error: show("danger") };

function Item({ message: m }: { message: ToastMessage }) {
  useEffect(() => {
    // Longer texts and errors stay longer.
    const t = setTimeout(() => dismiss(m.id), m.tone === "danger" ? 8_000 : 5_000);
    return () => clearTimeout(t);
  }, [m.id, m.tone]);
  const Icon = m.tone === "ok" ? CircleCheck : CircleAlert;
  return (
    <li className="anim-rise pointer-events-auto flex items-center gap-3 rounded-sm bg-ink py-1 pr-1 pl-4 text-white shadow-float">
      <Icon aria-hidden className={cx("size-5 shrink-0", m.tone === "ok" ? "text-[#8fd6ab]" : "text-[#ffb4ab]")} />
      <span className="py-2 text-sm font-medium">{m.text}</span>
      {m.link && <a href={m.link.href} className="on-brand quiet-link shrink-0 text-sm font-semibold">{m.link.label}</a>}
      <button type="button" aria-label="Dismiss message" onClick={() => dismiss(m.id)} className="ml-auto grid size-11 shrink-0 place-items-center rounded-sm outline-offset-[-4px] hover:bg-white/10 focus-visible:outline-white">
        <X aria-hidden className="size-4" />
      </button>
    </li>
  );
}

export function Toaster() {
  const list = useSyncExternalStore((l) => { listeners.add(l); return () => listeners.delete(l); }, () => messages, () => none);
  return (
    <div role="status" aria-live="polite" className="pointer-events-none fixed inset-x-4 bottom-4 z-50 sm:left-auto sm:w-96">
      <ul role="list" className="space-y-2">{list.map((m) => <Item key={m.id} message={m} />)}</ul>
    </div>
  );
}
