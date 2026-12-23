import { ChevronLeft, ChevronRight } from "lucide-react";
import Link from "next/link";
import { number } from "../lib/format";
import { buttonClass } from "./button-class";

/** Page numbers in URLs start at 1, in the API at 0. */
export function Pager({ page, totalPages, href }: { page: number; totalPages: number; href: (page: number) => string }) {
  if (totalPages <= 1) return null;
  const off = buttonClass("secondary", "pointer-events-none border-line text-muted");
  return (
    <nav aria-label="Pages" className="mt-10 flex flex-wrap items-center gap-4">
      {page > 0
        ? <Link className={buttonClass("secondary")} href={href(page)} rel="prev"><ChevronLeft aria-hidden className="size-4" />Previous</Link>
        : <span className={off} aria-hidden><ChevronLeft className="size-4" />Previous</span>}
      <span className="num text-sm text-muted">Page {number(page + 1)} of {number(totalPages)}</span>
      {page + 1 < totalPages
        ? <Link className={buttonClass("secondary")} href={href(page + 2)} rel="next">Next<ChevronRight aria-hidden className="size-4" /></Link>
        : <span className={off} aria-hidden>Next<ChevronRight className="size-4" /></span>}
    </nav>
  );
}
