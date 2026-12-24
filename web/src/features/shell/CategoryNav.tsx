"use client";
import Link from "next/link";
import { usePathname } from "next/navigation";
import type { Category } from "@/shared/api/types";
import { cx } from "@/shared/lib/cx";

const VISIBLE = 5;

/** The categories in the header of wide screens. Phones have them in the menu. */
export function CategoryNav({ categories }: { categories: Category[] }) {
  const path = usePathname();
  const links = [{ href: "/search", name: "All products" }, ...categories.slice(0, VISIBLE).map((c) => ({ href: `/c/${c.id}`, name: c.name }))];
  return (
    <nav aria-label="Categories" className="min-w-0 max-lg:hidden">
      <ul role="list" className="flex gap-x-6">
        {links.map((l) => {
          const on = path === l.href;
          return (
            <li key={l.href} className="min-w-0">
              <Link href={l.href} aria-current={on ? "page" : undefined}
                className={cx("flex min-h-11 items-center underline-offset-8 hover:underline", on && "underline decoration-2")}><span className="truncate">{l.name}</span></Link>
            </li>
          );
        })}
      </ul>
    </nav>
  );
}
