import Link from "next/link";
import type { ReactNode } from "react";

export interface Figure { label: string; value: ReactNode; href?: string }

/** The day's numbers in one row. A number that leads somewhere is a link. */
export function Figures({ items }: { items: Figure[] }) {
  return (
    <dl className="panel grid grid-cols-2 overflow-hidden lg:auto-cols-fr lg:grid-flow-col lg:grid-cols-none">
      {items.map((f) => (
        <div key={f.label} className="relative -mb-px flex flex-col justify-between gap-1 border-b border-line p-4 odd:border-r sm:p-5 lg:border-r lg:last:border-r-0">
          <dt className="text-sm text-muted">{f.href ? <Link href={f.href} className="underline-offset-4 outline-offset-[-3px] after:absolute after:inset-0 hover:underline">{f.label}</Link> : f.label}</dt>
          <dd className="num text-xl font-semibold">{f.value}</dd>
        </div>
      ))}
    </dl>
  );
}
