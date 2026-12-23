import Link from "next/link";
import { AdjustStock } from "@/features/seller";
import type { InventoryRow, Page } from "@/shared/api/types";
import { cx } from "@/shared/lib/cx";
import { number } from "@/shared/lib/format";
import { first, pageNumber, query } from "@/shared/lib/url";
import { sessionApi } from "@/shared/server/api";
import { requireSeller } from "@/shared/server/session";
import { Empty, Pager, StockTag } from "@/shared/ui";

export const metadata = { title: "Stock" };
type Props = { params: Promise<{ shop: string }>; searchParams: Promise<Record<string, string | string[] | undefined>> };

export default async function Inventory({ params, searchParams }: Props) {
  const [{ shop }, search] = await Promise.all([params, searchParams]);
  const session = await requireSeller(shop, "/seller/inventory", "inventory");
  const low = first(search.lowStock) === "true";
  const list = await sessionApi<Page<InventoryRow>>(session, shop, `/api/admin/inventory${query({ lowStock: low || undefined, page: pageNumber(search.page), size: 25 })}`);
  const tab = (on: boolean) => cx("inline-flex min-h-11 items-center rounded-sm px-3 text-sm font-medium", on ? "bg-brand text-white" : "hover:bg-plate");
  return (
    <>
      <h1 className="text-2xl">Stock</h1>
      <nav aria-label="Filter stock" className="mt-4 mb-6 flex gap-1">
        <Link href="/seller/inventory" aria-current={low ? undefined : "true"} className={tab(!low)}>Everything</Link>
        <Link href="/seller/inventory?lowStock=true" aria-current={low ? "true" : undefined} className={tab(low)}>Low or sold out</Link>
      </nav>
      {list.items.length === 0
        ? <Empty title={low ? "Nothing is running low" : "No stock yet"}>{low ? "Every variant has enough units." : "Stock appears here when you create a product."}</Empty>
        : <table className="w-full text-left max-md:block">
            <thead className="max-md:sr-only"><tr className="border-b border-line text-sm">
              <th scope="col" className="py-2">Item</th><th scope="col">Status</th><th scope="col" className="text-right">Available</th><th scope="col" className="px-6 text-right">Reserved</th><th scope="col"><span className="sr-only">Action</span></th>
            </tr></thead>
            <tbody className="max-md:block">
              {list.items.map((r) => (
                <tr key={r.variantId} className="border-b border-line max-md:grid max-md:grid-cols-[minmax(0,1fr)_auto] max-md:items-center max-md:gap-x-4 max-md:gap-y-1 max-md:py-4">
                  <th scope="row" className="py-3 font-normal max-md:p-0"><span className="font-semibold">{r.productName}</span>{r.label && `, ${r.label}`}<span className="block text-sm text-muted [overflow-wrap:anywhere]">{r.sku}</span></th>
                  <td className="max-md:justify-self-end"><StockTag status={r.status} /></td>
                  <td className="text-right font-semibold max-md:text-left"><span className="font-normal md:hidden">Available </span>{number(r.available)}<span className="ml-4 font-normal text-muted md:hidden">Reserved {number(r.reserved)}</span></td>
                  <td className="px-6 text-right max-md:hidden">{number(r.reserved)}</td>
                  <td className="py-2 text-right"><AdjustStock row={r} /></td>
                </tr>
              ))}
            </tbody>
          </table>}
      <Pager page={list.page} totalPages={list.totalPages} href={(p) => `/seller/inventory${query({ lowStock: low || undefined, page: p > 1 ? p : undefined })}`} />
    </>
  );
}
