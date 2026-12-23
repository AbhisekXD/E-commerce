import type { Metadata } from "next";
import Link from "next/link";
import { ProductGrid } from "@/features/catalog";
import { catalogApi } from "@/features/catalog/server";
import { cx } from "@/shared/lib/cx";
import { plural } from "@/shared/lib/format";
import { first, pageNumber, query } from "@/shared/lib/url";
import { Empty, Pager } from "@/shared/ui";

type Search = Promise<Record<string, string | string[] | undefined>>;
type Props = { params: Promise<{ shop: string }>; searchParams: Search };
const term = (raw: string | string[] | undefined) => (first(raw) ?? "").trim().slice(0, 100);

export async function generateMetadata({ searchParams }: Props): Promise<Metadata> {
  const q = term((await searchParams).q);
  return { title: q ? `Search: ${q}` : "All products", robots: { index: !q } };
}

export default async function SearchPage({ params, searchParams }: Props) {
  const [{ shop }, search] = await Promise.all([params, searchParams]);
  const q = term(search.q);
  const categories = await catalogApi.categories(shop);
  const category = categories.find((c) => String(c.id) === first(search.category));
  const p = { page: pageNumber(search.page), size: 24, ...(category && { category: category.id }) };
  const list = q ? await catalogApi.search(shop, { q, ...p }) : await catalogApi.products(shop, p);
  const href = (cat: number | undefined, page?: number) => `/search${query({ q, category: cat, page: page && page > 1 ? page : undefined })}`;
  const chip = (on: boolean) => cx("inline-flex min-h-11 items-center rounded-sm border px-4 font-medium", on ? "border-brand bg-brand text-white" : "border-field hover:bg-plate");
  return (
    <>
      <h1 className="text-2xl [overflow-wrap:anywhere]">{q ? <>Results for “{q}”</> : "All products"}</h1>
      <p className="num mt-1 text-muted" role="status">{plural(list.totalItems, "product")}{category && ` in ${category.name}`}</p>
      {categories.length > 1 && (
        <nav aria-label="Filter by category" className="mt-5 mb-9">
          <ul role="list" className="flex flex-wrap gap-2">
            <li><Link href={href(undefined)} aria-current={category ? undefined : "true"} className={chip(!category)}>All</Link></li>
            {categories.map((c) => <li key={c.id}><Link href={href(c.id)} aria-current={c === category ? "true" : undefined} className={chip(c === category)}>{c.name}</Link></li>)}
          </ul>
        </nav>
      )}
      {list.items.length > 0
        ? <ProductGrid products={list.items} eager={4} heading="h2" />
        : <Empty title="Nothing matches">Check the spelling, try a more general word{category ? ", or look in all categories" : ", or pick a category above"}.</Empty>}
      <Pager page={list.page} totalPages={list.totalPages} href={(n) => href(category?.id, n)} />
    </>
  );
}
