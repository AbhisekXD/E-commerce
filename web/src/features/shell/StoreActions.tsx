"use client";
import { Bell, Heart, LogOut, Menu, Package, ShieldCheck, ShoppingBag, Store, User, X } from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { Dialog, DropdownMenu } from "radix-ui";
import { useEffect, useState, type ComponentProps, type ReactNode } from "react";
import { isBuyer, isPlatformAdmin, sellerRole, useUser, type User as Person } from "@/features/auth";
import { useAddAfterSignIn, useCart } from "@/features/cart";
import { useNotifications, useNotificationStream } from "@/features/notifications";
import type { Category } from "@/shared/api/types";
import { cx } from "@/shared/lib/cx";
import { plural } from "@/shared/lib/format";
import { signOut } from "@/shared/lib/sign-out";

const icon = "relative grid size-11 place-items-center rounded-sm hover:bg-plate";
const labelled = "relative inline-flex min-h-11 items-center gap-2 rounded-sm px-2 hover:bg-plate";

function accountLinks(user: Person): { href: string; label: string; icon: ReactNode }[] {
  const size = "size-5 shrink-0";
  return [
    ...(isBuyer(user) ? [
      { href: "/account/orders", label: "Orders", icon: <Package aria-hidden className={size} /> },
      { href: "/wishlist", label: "Wishlist", icon: <Heart aria-hidden className={size} /> },
      { href: "/account/notifications", label: "Notifications", icon: <Bell aria-hidden className={size} /> },
    ] : []),
    ...(sellerRole(user) ? [{ href: "/seller", label: "Seller desk", icon: <Store aria-hidden className={size} /> }] : []),
    ...(isPlatformAdmin(user) ? [{ href: "/platform", label: "Platform desk", icon: <ShieldCheck aria-hidden className={size} /> }] : []),
  ];
}

export function StoreActions() {
  const user = useUser();
  const cart = useCart();
  const notes = useNotifications();
  const path = usePathname();
  useAddAfterSignIn();
  useNotificationStream();
  const count = cart.data?.itemCount ?? 0;
  const unread = notes.data?.items.some((n) => !n.read) ?? false;
  const next = encodeURIComponent(path);

  return (
    <div className="flex items-center sm:gap-1">
      {user === undefined && <span className="hidden h-11 w-24 sm:block" aria-hidden />}
      {/* Plain links: these leave the site, so they must not be prefetched. */}
      {user === null && <a href={`/login?next=${next}`} className={labelled}><User aria-hidden className="size-5" /><span className="max-sm:sr-only">Sign in</span></a>}
      {user && (
        <DropdownMenu.Root modal={false}>
          <DropdownMenu.Trigger className={labelled}>
            <User aria-hidden className="size-5" />
            {unread && <span className="absolute top-2 left-5 size-2.5 rounded-full border border-white bg-danger"><span className="sr-only">Unread notifications</span></span>}
            <span className="max-w-32 truncate max-sm:sr-only">{user.name ?? "Account"}</span>
          </DropdownMenu.Trigger>
          <DropdownMenu.Portal>
            <DropdownMenu.Content align="end" sideOffset={8} className="anim-rise z-30 min-w-60 rounded-sm bg-white p-2 text-ink shadow-float">
              {user.email && <DropdownMenu.Label className="max-w-64 truncate px-3 py-2 text-sm text-muted">{user.email}</DropdownMenu.Label>}
              {accountLinks(user).map((l) => (
                <DropdownMenu.Item key={l.href} asChild>
                  <Link href={l.href} className="flex min-h-11 items-center gap-3 rounded-sm px-3 outline-none data-highlighted:bg-plate">{l.icon}{l.label}</Link>
                </DropdownMenu.Item>
              ))}
              <DropdownMenu.Item onSelect={() => void signOut()} className="flex min-h-11 cursor-pointer items-center gap-3 rounded-sm px-3 outline-none data-highlighted:bg-plate"><LogOut aria-hidden className="size-5" />Sign out</DropdownMenu.Item>
            </DropdownMenu.Content>
          </DropdownMenu.Portal>
        </DropdownMenu.Root>
      )}
      {(user === null || isBuyer(user)) && <Link href="/wishlist" prefetch={false} aria-label="Wishlist" className={cx(labelled, "max-sm:hidden")}><Heart aria-hidden className="size-5" /></Link>}
      <Link href="/cart" aria-label={count ? `Cart, ${plural(count, "item")}` : "Cart"} className={labelled}>
        <ShoppingBag aria-hidden className="size-5" />
        {count > 0 && <span data-testid="cart-count" className="num absolute top-0.5 left-5 grid h-5 min-w-5 place-items-center rounded-full bg-brand px-1 text-xs font-semibold text-white">{count > 99 ? "99+" : count}</span>}
      </Link>
    </div>
  );
}

/** A side sheet for phones. Shared by the shop, the seller desk and the platform desk. */
export function Sheet({ label, children, ...trigger }: { label: string; children: (close: () => void) => ReactNode } & Omit<ComponentProps<"button">, "children">) {
  const [open, setOpen] = useState(false);
  const path = usePathname();
  useEffect(() => setOpen(false), [path]);
  return (
    <Dialog.Root open={open} onOpenChange={setOpen}>
      <Dialog.Trigger {...trigger} aria-label={label}><Menu aria-hidden className="size-6" /></Dialog.Trigger>
      <Dialog.Portal>
        <Dialog.Overlay className="anim-fade fixed inset-0 z-40 bg-ink/55" />
        <Dialog.Content aria-describedby={undefined} className="anim-sheet fixed inset-y-0 left-0 z-40 w-[min(20rem,85vw)] overflow-y-auto bg-white p-4 text-ink shadow-float">
          <div className="mb-2 flex items-center justify-between">
            <Dialog.Title className="px-3 text-xl">{label}</Dialog.Title>
            <Dialog.Close aria-label="Close" className="grid size-11 place-items-center rounded-sm hover:bg-plate"><X aria-hidden className="size-5" /></Dialog.Close>
          </div>
          {children(() => setOpen(false))}
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  );
}

export function MobileMenu({ categories }: { categories: Category[] }) {
  return (
    <Sheet label="Menu" className={`${icon} -ml-2 lg:hidden`}>
      {(close) => (
        <nav aria-label="Categories">
          <ul role="list">
            {[{ href: "/", name: "Home" }, { href: "/search", name: "All products" }, ...categories.map((c) => ({ href: `/c/${c.id}`, name: c.name }))].map((l) => (
              <li key={l.href}><Link href={l.href} onClick={close} className="flex min-h-12 items-center rounded-sm px-3 text-lg hover:bg-plate">{l.name}</Link></li>
            ))}
          </ul>
        </nav>
      )}
    </Sheet>
  );
}
