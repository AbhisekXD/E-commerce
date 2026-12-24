import { Search } from "lucide-react";
import Link from "next/link";
import type { Category, Shop } from "@/shared/api/types";
import { shopTagline } from "@/shared/lib/theme";
import { CategoryNav } from "./CategoryNav";
import { MobileMenu, StoreActions } from "./StoreActions";

const VISIBLE = 8;

function SearchForm() {
  return (
    <form action="/search" role="search" className="flex w-full rounded-sm bg-plate">
      <label htmlFor="q" className="sr-only">Search products</label>
      <input id="q" name="q" type="search" required maxLength={100} placeholder="Search products" autoComplete="off" enterKeyHint="search"
        className="h-11 min-w-0 flex-1 rounded-l-sm bg-transparent px-4 text-ink outline-offset-0" />
      <button type="submit" aria-label="Search" className="grid h-11 w-12 place-items-center rounded-r-sm hover:bg-line"><Search aria-hidden className="size-5" /></button>
    </form>
  );
}

export function SkipLink() {
  return <a href="#main" className="sr-only z-50 bg-white px-4 py-3 font-semibold text-ink focus:not-sr-only focus:fixed focus:top-2 focus:left-2">Skip to content</a>;
}

export function StoreHeader({ shop, categories }: { shop: Shop; categories: Category[] }) {
  return (
    <>
      <SkipLink />
      <header className="z-30 border-b border-line bg-white lg:sticky lg:top-0">
        <div className="shell flex flex-wrap items-center gap-x-3 gap-y-2 py-2 max-lg:pb-3 lg:min-h-18 lg:flex-nowrap lg:gap-x-9">
          <MobileMenu categories={categories} />
          <Link href="/" className="min-w-0 shrink-0 truncate text-xl font-semibold tracking-tight max-lg:-ml-1 max-lg:max-w-[42vw] lg:max-w-56">{shop.name}</Link>
          <CategoryNav categories={categories} />
          <div className="order-last w-full lg:order-none lg:ml-auto lg:w-64 lg:shrink-0"><SearchForm /></div>
          <div className="shrink-0 max-lg:ml-auto"><StoreActions /></div>
        </div>
      </header>
    </>
  );
}

export function StoreFooter({ shop, categories }: { shop: Shop; categories: Category[] }) {
  const link = "inline-flex min-h-9 items-center text-muted hover:text-ink hover:underline hover:underline-offset-4";
  const title = "mb-2 text-base tracking-normal";
  const tagline = shopTagline(shop);
  return (
    <footer className="mt-auto border-t border-line">
      <div className="shell grid gap-x-12 gap-y-10 py-10 sm:grid-cols-2 lg:grid-cols-[minmax(0,1.6fr)_1fr_1fr_1fr] lg:py-14">
        <div className="sm:max-lg:col-span-2">
          <p className="text-xl font-semibold tracking-tight [overflow-wrap:anywhere]">{shop.name}</p>
          {tagline && <p className="mt-2 max-w-sm text-muted">{tagline}</p>}
        </div>
        <nav aria-label="Categories, footer"><h2 className={title}>Shop</h2>
          <ul role="list">
            <li><Link href="/search" className={link}>All products</Link></li>
            {categories.slice(0, VISIBLE).map((c) => <li key={c.id}><Link href={`/c/${c.id}`} className={link}>{c.name}</Link></li>)}
          </ul></nav>
        <nav aria-label="Account"><h2 className={title}>Your account</h2>
          <ul role="list">
            <li><Link href="/account/orders" prefetch={false} className={link}>Orders</Link></li>
            <li><Link href="/wishlist" prefetch={false} className={link}>Wishlist</Link></li>
            <li><Link href="/account/notifications" prefetch={false} className={link}>Notifications</Link></li>
            <li><Link href="/cart" className={link}>Cart</Link></li>
          </ul></nav>
        <nav aria-label="For the shop"><h2 className={title}>For the shop</h2>
          <ul role="list"><li><Link href="/seller" prefetch={false} className={link}>Seller desk</Link></li></ul></nav>
      </div>
    </footer>
  );
}
