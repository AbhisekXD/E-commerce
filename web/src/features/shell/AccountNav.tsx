"use client";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { cx } from "@/shared/lib/cx";

const links = [
  { href: "/account/orders", label: "Orders" }, { href: "/wishlist", label: "Wishlist" }, { href: "/account/notifications", label: "Notifications" },
];

/** Moves between the pages of a buyer's account. */
export function AccountNav() {
  const path = usePathname();
  return (
    <nav aria-label="Your account" className="no-bar mb-8 overflow-x-auto border-b border-line lg:mb-10">
      <ul role="list" className="flex gap-x-7">
        {links.map((l) => {
          const on = path === l.href || path.startsWith(`${l.href}/`);
          return <li key={l.href} className="shrink-0"><Link href={l.href} aria-current={on ? "page" : undefined} className={cx("flex min-h-12 items-center border-b-2 outline-offset-[-3px]", on ? "border-ink font-medium" : "border-transparent text-muted hover:text-ink")}>{l.label}</Link></li>;
        })}
      </ul>
    </nav>
  );
}
