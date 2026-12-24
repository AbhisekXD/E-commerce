import Link from "next/link";
import type { AdminProductRow, Page } from "@/shared/api/types";
import { money, number, plural } from "@/shared/lib/format";
import { first, pageNumber, query } from "@/shared/lib/url";
import { sessionApi } from "@/shared/server/api";
import { requireSeller } from "@/shared/server/session";
import { Button, buttonClass, Empty, Pager, Plate, Tag, TextField } from "@/shared/ui";

export const metadata = { title: "Products" };
type Props = { params: Promise<{ shop: string }>; searchParams: Promise<Record<string, string | string[] | undefined>> };

export default async function Products({ params, searchParams }: Props) {
  const [{ shop }, search] = await Promise.all([params, searchParams]);
  const session = await requireSeller(shop, "/seller/products", "catalog");
  const q = (first(search.q) ?? "").trim().slice(0, 100);
  const list = await sessionApi<Page<AdminProductRow>>(session, shop, `/api/admin/products${query({ q, page: pageNumber(search.page), size: 20 })}`);
  return (
    <>
      <div className="flex flex-wrap items-center justify-between gap-4"><h1 className="text-2xl">Products</h1><Link href="/seller/products/new" className={buttonClass()}>New product</Link></div>
      <form action="/seller/products" role="search" className="mt-5 flex max-w-lg gap-2">
        <TextField id="q" name="q" type="search" label="Search products" hideLabel wrapClass="flex-1" placeholder="Search by name" defaultValue={q} key={q} />
        <Button type="submit" tone="secondary">Search</Button>
      </form>
      {list.items.length === 0
        ? <Empty title={q ? "Nothing matches" : "No products yet"}>{q ? "Check the spelling or search for another word." : "Create the first product to open your shop."}</Empty>
        : <ul role="list" className="mt-5 panel divide-y divide-line overflow-hidden">
            {list.items.map((p, i) => (
              <li key={p.id} className="relative grid grid-cols-[4rem_minmax(0,1fr)] items-center gap-x-4 gap-y-1 px-4 py-3 hover:bg-canvas sm:px-5 md:grid-cols-[4rem_minmax(0,1fr)_9rem_8rem_6rem]">
                <Plate src={p.imageUrl} alt="" priority={i === 0} sizes="64px" className="size-16 max-md:row-span-2" />
                <div className="min-w-0"><Link href={`/seller/products/${p.id}`} className="font-medium after:absolute after:inset-0 hover:underline">{p.name}</Link><p className="text-sm text-muted">{plural(p.variantCount, "variant")}</p></div>
                <p className="num max-md:hidden">{p.minPrice !== null && p.maxPrice !== null && (p.minPrice === p.maxPrice ? money(p.minPrice) : `${money(p.minPrice)} to ${money(p.maxPrice)}`)}</p>
                <p className="num max-md:hidden">{number(p.totalStock)} in stock</p>
                <div className="flex items-center gap-3 md:justify-self-end"><Tag tone={p.active ? "ok" : "neutral"}>{p.active ? "Shown" : "Hidden"}</Tag><span className="num text-sm md:hidden">{number(p.totalStock)} in stock</span></div>
              </li>
            ))}
          </ul>}
      <Pager page={list.page} totalPages={list.totalPages} href={(n) => `/seller/products${query({ q, page: n > 1 ? n : undefined })}`} />
    </>
  );
}
