import type { Metadata } from "next";
import Link from "next/link";
import { CategoryFilter, ListingHead, ProductGrid, SortMenu } from "@/features/catalog";
import { catalogApi, toSort } from "@/features/catalog/server";
import { ApiError } from "@/shared/api/errors";
import { plural } from "@/shared/lib/format";
import { first, pageNumber, query } from "@/shared/lib/url";
import { buttonClass, Crumbs, Empty, Pager } from "@/shared/ui";

type Search = Promise<Record<string, string | string[] | undefined>>;
type Props = { params: Promise<{ shop: string }>; searchParams: Search };
function searchDown(e: unknown): null {
  if (e instanceof ApiError && (e.retryable || e.code === "RESOURCE_NOT_FOUND")) return null;
  throw e;
}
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
  const sort = toSort(first(search.sort));
  const p = { page: pageNumber(search.page), size: 24, ...(category && { category: category.id }) };
  // Search is a separate part of the API. When it is down or missing, the shop itself must still open.
  const list = q ? await catalogApi.search(shop, { q, ...p }).catch(searchDown) : await catalogApi.products(shop, { ...p, sort });
  const href = (cat: number | undefined, page?: number) => `/search${query({ q, category: cat, sort: q || sort === "newest" ? undefined : sort, page: page && page > 1 ? page : undefined })}`;
  return (
    <div className="shell pt-5 pb-20 lg:pt-6 lg:pb-28">
      <ListingHead title={q ? <>Results for “{q}”</> : "All products"} count={!!list && `${plural(list.totalItems, "product")}${category ? ` in ${category.name}` : ""}`}
        crumbs={<Crumbs trail={[{ href: "/", label: "Home" }]} here={q ? "Search" : "All products"} />}>
        {!q && list && list.totalItems > 1 && <SortMenu value={sort} />}
      </ListingHead>
      <CategoryFilter categories={categories} current={category?.id} href={(id) => (q ? href(id) : id ? `/c/${id}` : "/search")} />
        {!list && <Empty title="Search is not available right now" action={<Link href="/search" className={buttonClass()}>See all products</Link>}>You can still browse every category.</Empty>}
        {list && (list.items.length > 0
          ? <ProductGrid products={list.items} eager={4} heading="h2" />
          : <Empty title="Nothing matches" action={<Link href="/search" className={buttonClass()}>See all products</Link>}>Check the spelling, try a more general word{category ? ", or look in all categories" : ""}.</Empty>)}
        {list && <Pager page={list.page} totalPages={list.totalPages} href={(n) => href(category?.id, n)} />}
    </div>
  );
}
