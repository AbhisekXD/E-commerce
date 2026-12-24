import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { ListingHead, ProductGrid, SortMenu } from "@/features/catalog";
import { catalogApi, toSort } from "@/features/catalog/server";
import { plural } from "@/shared/lib/format";
import { first, pageNumber, query } from "@/shared/lib/url";
import { Crumbs, Empty, Pager } from "@/shared/ui";

type Props = { params: Promise<{ shop: string; category: string }>; searchParams: Promise<Record<string, string | string[] | undefined>> };

async function load(shop: string, raw: string) {
  const category = (await catalogApi.categories(shop)).find((c) => String(c.id) === raw);
  return category ?? notFound();
}

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const { shop, category } = await params;
  return { title: (await load(shop, category)).name };
}

export default async function CategoryPage({ params, searchParams }: Props) {
  const [{ shop, category: raw }, search] = await Promise.all([params, searchParams]);
  const category = await load(shop, raw);
  const sort = toSort(first(search.sort));
  const page = pageNumber(search.page);
  const list = await catalogApi.products(shop, { category: category.id, page, size: 24, sort });
  return (
    <div className="shell pt-5 pb-20 lg:pt-6 lg:pb-28">
      <ListingHead title={category.name} count={plural(list.totalItems, "product")} crumbs={<Crumbs trail={[{ href: "/", label: "Home" }]} here={category.name} />}>
        {list.totalItems > 1 && <SortMenu value={sort} />}
      </ListingHead>
      {list.items.length > 0
        ? <ProductGrid products={list.items} eager={4} heading="h2" />
        : <Empty title="Nothing in this category yet">New products are added here as they arrive.</Empty>}
      <Pager page={list.page} totalPages={list.totalPages} href={(p) => `/c/${category.id}${query({ sort: sort === "newest" ? undefined : sort, page: p > 1 ? p : undefined })}`} />
    </div>
  );
}
