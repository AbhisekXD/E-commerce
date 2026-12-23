"use client";
import { ArrowLeft, Boxes, ChartColumn, LogOut, ReceiptText, Shirt, Store, Tags } from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import type { ReactNode } from "react";
import { cx } from "@/shared/lib/cx";
import { signOut } from "@/shared/lib/sign-out";
import { Sheet } from "./StoreActions";

const icons = { summary: ChartColumn, orders: ReceiptText, products: Shirt, categories: Tags, inventory: Boxes, shops: Store };
export interface DeskLink { href: string; label: string; icon: keyof typeof icons }

function DeskNav({ links, onBrand, onNavigate }: { links: DeskLink[]; onBrand: boolean; onNavigate?: () => void }) {
  const path = usePathname();
  // The longest matching link wins, so "/seller" is not active on "/seller/orders".
  const active = links.filter((l) => path === l.href || path.startsWith(`${l.href}/`)).sort((a, b) => b.href.length - a.href.length)[0];
  return (
    <ul role="list" className="space-y-1">
      {links.map((l) => {
        const Icon = icons[l.icon];
        const on = l === active;
        return (
          <li key={l.href}>
            <Link href={l.href} {...(onNavigate && { onClick: onNavigate })} aria-current={on ? "page" : undefined}
              className={cx("flex min-h-11 items-center gap-3 rounded-sm px-3 font-medium", onBrand
                ? on ? "bg-white text-brand-deep" : "hover:bg-white/15"
                : on ? "bg-brand text-white" : "hover:bg-plate")}>
              <Icon aria-hidden className="size-5 shrink-0" />{l.label}
            </Link>
          </li>
        );
      })}
    </ul>
  );
}

export function DeskShell({ title, subtitle, links, back, children }:
  { title: string; subtitle: string; links: DeskLink[]; back: { href: string; label: string } | null; children: ReactNode }) {
  const foot = "flex min-h-11 w-full items-center gap-3 rounded-sm px-3 font-medium";
  const rest = (hover: string) => (
    <>
      {back && <Link href={back.href} className={cx(foot, hover)}><ArrowLeft aria-hidden className="size-5" />{back.label}</Link>}
      <button type="button" onClick={() => void signOut()} className={cx(foot, hover)}><LogOut aria-hidden className="size-5" />Sign out</button>
    </>
  );
  return (
    <div className="flex min-h-dvh flex-col lg:grid lg:grid-cols-[15.5rem_minmax(0,1fr)]">
      <a href="#main" className="sr-only z-50 bg-white px-4 py-3 font-semibold text-ink focus:not-sr-only focus:fixed focus:top-2 focus:left-2">Skip to content</a>
      <header className="on-brand bg-brand text-white">
        <div className="flex items-center gap-2 px-4 py-2.5 lg:hidden">
          <Sheet label={subtitle} className="-ml-2 grid size-11 place-items-center rounded-sm hover:bg-white/15">
            {(close) => <nav aria-label={subtitle}><DeskNav links={links} onBrand={false} onNavigate={close} /><div className="mt-4 border-t border-line pt-4">{rest("hover:bg-plate")}</div></nav>}
          </Sheet>
          <p className="min-w-0 truncate text-lg font-bold [font-stretch:118%]">{title}</p>
        </div>
        <div className="sticky top-0 hidden h-dvh flex-col overflow-y-auto p-4 lg:flex">
          <p className="px-3 pt-2 text-lg leading-tight font-bold [font-stretch:118%] [overflow-wrap:anywhere]">{title}</p>
          <p className="mb-6 px-3 text-sm">{subtitle}</p>
          <nav aria-label={subtitle}><DeskNav links={links} onBrand /></nav>
          <div className="mt-auto pt-6">{rest("hover:bg-white/15")}</div>
        </div>
      </header>
      <main id="main" tabIndex={-1} className="w-full max-w-[78rem] min-w-0 px-4 py-7 outline-none sm:px-8 lg:py-10">{children}</main>
    </div>
  );
}
