import Link from "next/link";
import type { ReactNode } from "react";

/** The frame of every page of the shop except the front page and the product pages. */
export function StorePage({ title, intro, nav, children }: { title: ReactNode; intro?: ReactNode; nav?: ReactNode; children: ReactNode }) {
  return (
    <div className="shell pt-7 pb-20 lg:pt-10 lg:pb-28">
      {nav}
      <div className="mb-7 lg:mb-9"><h1 className="text-2xl [overflow-wrap:anywhere]">{title}</h1>{intro && <div className="mt-2 text-muted">{intro}</div>}</div>
      {children}
    </div>
  );
}

export function Crumbs({ trail, here }: { trail: { href: string; label: string }[]; here: string }) {
  return (
    <nav aria-label="Breadcrumb" className="text-sm text-muted">
      <ol className="flex flex-wrap items-center gap-x-2">
        {trail.map((t) => <li key={t.href} className="flex items-center gap-x-2"><Link href={t.href} className="inline-flex min-h-6 items-center hover:underline hover:underline-offset-4">{t.label}</Link><span aria-hidden>/</span></li>)}
        <li aria-current="page" className="text-ink">{here}</li>
      </ol>
    </nav>
  );
}
