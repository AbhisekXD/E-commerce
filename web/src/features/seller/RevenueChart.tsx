"use client";
import { useState } from "react";
import type { SellerSummary } from "@/shared/api/types";
import { calendarDay, money, moneyCompact, plural } from "@/shared/lib/format";

/** A clean top for the axis: 1, 2 or 5 times a power of ten. */
export function niceMax(max: number): number {
  if (max <= 0) return 100;
  const power = 10 ** Math.floor(Math.log10(max));
  return ([1, 2, 5, 10].find((m) => m * power >= max) ?? 10) * power;
}

export function RevenueChart({ days }: { days: SellerSummary["revenueByDay"] }) {
  const [active, setActive] = useState<number | null>(null);
  const top = niceMax(Math.max(0, ...days.map((d) => d.revenue)));
  const every = Math.max(1, Math.ceil(days.length / 6));
  const shown = active === null ? undefined : days[active];
  if (days.every((d) => d.revenue === 0)) return <p className="mt-4 text-muted">No paid orders in this period yet.</p>;
  return (
    <div className="mt-4">
      <p className="num min-h-7 text-sm" aria-hidden>
        {shown ? <><span className="font-semibold">{money(shown.revenue)}</span> on {calendarDay(shown.date)}, {plural(shown.orders, "order")}</> : <span className="text-muted">Choose a bar for the day&apos;s figures</span>}
      </p>
      <div aria-hidden className="mt-2 grid grid-cols-[3.25rem_minmax(0,1fr)] gap-x-2">
        <div className="num relative h-56 text-right text-sm text-muted">
          {[1, 0.5, 0].map((f) => <span key={f} className="absolute right-0 -translate-y-1/2" style={{ top: `${(1 - f) * 100}%` }}>{moneyCompact(top * f)}</span>)}
        </div>
        <div className="relative h-56" onPointerLeave={() => setActive(null)}>
          {[0, 50, 100].map((y) => <span key={y} className="absolute inset-x-0 h-px bg-line" style={{ top: `${y}%` }} />)}
          <div className="absolute inset-0 flex">
            {days.map((d, i) => (
              <div key={d.date} className="flex h-full min-w-0 flex-1 items-end justify-center px-px" onPointerEnter={() => setActive(i)} onPointerDown={() => setActive(i)}>
                <div className={`w-full max-w-6 rounded-t-sm ${active === null || active === i ? "bg-brand" : "bg-brand/45"}`} style={{ height: `${(d.revenue / top) * 100}%` }} />
              </div>
            ))}
          </div>
        </div>
        <div className="num col-start-2 mt-2 flex text-sm text-muted">
          {days.map((d, i) => <span key={d.date} className="relative h-5 min-w-0 flex-1">{i % every === 0 && <span className={`absolute left-0 whitespace-nowrap ${(i / every) % 2 === 1 ? "max-sm:hidden" : ""}`}>{calendarDay(d.date)}</span>}</span>)}
        </div>
      </div>
      <details className="mt-4">
        <summary className="inline-flex min-h-11 items-center font-medium underline underline-offset-4">Show as a table</summary>
        <table className="mt-2 w-full max-w-md text-left">
          <thead><tr className="border-b border-line text-sm"><th scope="col" className="py-2">Day</th><th scope="col" className="py-2 text-right">Orders</th><th scope="col" className="py-2 text-right">Revenue</th></tr></thead>
          <tbody>{days.map((d) => <tr key={d.date} className="border-b border-line"><th scope="row" className="py-2 font-normal">{calendarDay(d.date)}</th><td className="py-2 text-right">{d.orders}</td><td className="py-2 text-right">{money(d.revenue)}</td></tr>)}</tbody>
        </table>
      </details>
    </div>
  );
}
