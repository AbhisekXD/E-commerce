import { Search } from "lucide-react";
import Link from "next/link";
import type { Category, Shop } from "@/shared/api/types";
import { MobileMenu, StoreActions } from "./StoreActions";

const VISIBLE = 8;

function SearchForm() {
  return (
    <form action="/search" role="search" className="flex w-full">
      <label htmlFor="q" className="sr-only">Search products</label>
      <input id="q" name="q" type="search" required maxLength={100} placeholder="Search products" autoComplete="off" enterKeyHint="search"
        className="h-11 min-w-0 flex-1 rounded-l-sm bg-white px-4 text-ink outline-offset-0" />
      <button type="submit" aria-label="Search" className="grid h-11 w-12 place-items-center rounded-r-sm bg-white text-brand hover:bg-plate"><Search aria-hidden className="size-5" /></button>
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
      <header className="on-brand bg-brand text-white">
        <div className="shell flex flex-wrap items-center gap-x-6 gap-y-2 py-2.5 lg:flex-nowrap lg:py-3.5">
          <MobileMenu categories={categories} />
          <Link href="/" className="min-w-0 truncate text-xl font-bold [font-stretch:120%] max-lg:-ml-3">{shop.name}</Link>
          <div className="order-last w-full lg:order-none lg:mx-auto lg:max-w-xl"><SearchForm /></div>
          <div className="ml-auto lg:ml-0"><StoreActions /></div>
        </div>
        {categories.length > 0 && (
          <nav aria-label="Categories" className="hidden bg-brand-deep lg:block">
            <ul role="list" className="shell flex gap-x-7">
              {categories.slice(0, VISIBLE).map((c) => (
                <li key={c.id}><Link href={`/c/${c.id}`} className="flex min-h-11 items-center text-sm font-medium hover:underline hover:underline-offset-4">{c.name}</Link></li>
              ))}
            </ul>
          </nav>
        )}
      </header>
    </>
  );
}

export function StoreFooter({ shop, categories }: { shop: Shop; categories: Category[] }) {
  const link = "inline-flex min-h-9 items-center hover:underline hover:underline-offset-4";
  return (
    <footer className="mt-auto bg-plate">
      <div className="shell grid gap-8 py-10 sm:grid-cols-[1fr_auto_auto] sm:gap-16">
        <p className="text-lg font-bold [font-stretch:118%]">{shop.name}</p>
        {categories.length > 0 && (
          <nav aria-label="Categories, footer"><h2 className="mb-1 text-base [font-stretch:100%]">Shop</h2>
            <ul role="list">{categories.slice(0, VISIBLE).map((c) => <li key={c.id}><Link href={`/c/${c.id}`} className={link}>{c.name}</Link></li>)}</ul></nav>
        )}
        <nav aria-label="Account"><h2 className="mb-1 text-base [font-stretch:100%]">Your account</h2>
          <ul role="list">
            <li><Link href="/account/orders" prefetch={false} className={link}>Orders</Link></li>
            <li><Link href="/wishlist" prefetch={false} className={link}>Wishlist</Link></li>
            <li><Link href="/cart" className={link}>Cart</Link></li>
          </ul></nav>
      </div>
    </footer>
  );
}
