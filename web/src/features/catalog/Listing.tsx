import Link from "next/link";
import type { ReactNode } from "react";
import type { Category } from "@/shared/api/types";
import { cx } from "@/shared/lib/cx";

export function ListingHead({ crumbs, title, count, children }: { crumbs: ReactNode; title: ReactNode; count?: string | false | undefined; children?: ReactNode }) {
  return (
    <>
      {crumbs}
      <div className="mt-5 mb-7 flex flex-wrap items-end justify-between gap-x-8 gap-y-5 lg:mt-7 lg:mb-9">
        <div className="min-w-0"><h1 className="text-2xl [overflow-wrap:anywhere]">{title}</h1>{count && <p className="num mt-1 text-muted" role="status">{count}</p>}</div>
        {children}
      </div>
    </>
  );
}

/** Narrows search results to one category. */
export function CategoryFilter({ categories, current, href }: { categories: Category[]; current: number | undefined; href: (category: number | undefined) => string }) {
  if (categories.length < 2) return null;
  return (
    <nav aria-label="Filter by category" className="no-bar -mx-4 mb-7 overflow-x-auto px-4 lg:mx-0 lg:px-0">
      <ul role="list" className="flex gap-x-6 border-b border-line">
        {[{ id: undefined, name: "Everything" }, ...categories].map((c) => {
          const on = c.id === current;
          return <li key={c.id ?? "all"} className="shrink-0"><Link href={href(c.id)} aria-current={on ? "true" : undefined} className={cx("-mb-px flex min-h-11 items-center border-b-2", on ? "border-ink font-medium" : "border-transparent text-muted hover:text-ink")}>{c.name}</Link></li>;
        })}
      </ul>
    </nav>
  );
}
