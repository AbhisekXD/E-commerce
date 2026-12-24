import { CircleAlert, CircleCheck, Info, TriangleAlert } from "lucide-react";
import type { ReactNode } from "react";
import { cx } from "../lib/cx";

export type Tone = "neutral" | "ok" | "warn" | "danger" | "brand";
const washes: Record<Tone, string> = {
  neutral: "bg-plate text-ink", ok: "bg-ok-wash text-ok", warn: "bg-warn-wash text-warn",
  danger: "bg-danger-wash text-danger", brand: "bg-brand-wash text-brand-deep",
};
const icons = { neutral: Info, ok: CircleCheck, warn: TriangleAlert, danger: CircleAlert, brand: Info };

export function Notice({ tone = "neutral", children, className }: { tone?: Tone; children: ReactNode; className?: string }) {
  const Icon = icons[tone];
  return (
    <div role={tone === "danger" ? "alert" : "status"} className={cx("flex gap-3 rounded-sm px-4 py-3 text-sm font-medium", washes[tone], className)}>
      <Icon aria-hidden className="mt-0.5 size-5 shrink-0" />
      <div className="min-w-0">{children}</div>
    </div>
  );
}

export function Tag({ tone = "neutral", children }: { tone?: Tone; children: ReactNode }) {
  return <span className={cx("inline-block rounded-sm px-2 py-0.5 text-sm font-medium whitespace-nowrap", washes[tone])}>{children}</span>;
}

export function Empty({ title, children, action, level: H = "h2" }: { title: string; children?: ReactNode; action?: ReactNode; level?: "h1" | "h2" }) {
  return (
    <div className="border-t border-line py-10 sm:py-14">
      <H className="text-2xl">{title}</H>
      {children && <div className="mt-3 max-w-xl text-muted">{children}</div>}
      {action && <div className="mt-6 flex flex-wrap gap-3">{action}</div>}
    </div>
  );
}

export function Skeletons({ rows, className }: { rows: number; className: string }) {
  return (
    <div role="status">
      <span className="sr-only">Loading</span>
      {Array.from({ length: rows }, (_, i) => <div key={i} aria-hidden className={cx("skeleton mb-4", className)} />)}
    </div>
  );
}
