import Link from "next/link";
import type { AdminOrder, OrderStatus, Page } from "@/shared/api/types";
import { cx } from "@/shared/lib/cx";
import { dateTime, money, plural } from "@/shared/lib/format";
import { first, pageNumber, query } from "@/shared/lib/url";
import { sessionApi } from "@/shared/server/api";
import { requireSeller } from "@/shared/server/session";
import { Empty, orderLabel, OrderTag, Pager } from "@/shared/ui";

export const metadata = { title: "Orders" };
type Props = { params: Promise<{ shop: string }>; searchParams: Promise<Record<string, string | string[] | undefined>> };
const isStatus = (s: string | undefined): s is OrderStatus => !!s && Object.hasOwn(orderLabel, s);

export default async function SellerOrders({ params, searchParams }: Props) {
  const [{ shop }, search] = await Promise.all([params, searchParams]);
  const session = await requireSeller(shop, "/seller/orders", "orders");
  const raw = first(search.status);
  const status = isStatus(raw) ? raw : undefined;
  const list = await sessionApi<Page<AdminOrder>>(session, shop, `/api/admin/orders${query({ status, page: pageNumber(search.page), size: 20 })}`);
  const tab = (on: boolean) => cx("inline-flex min-h-11 items-center rounded-sm px-3 text-sm font-medium", on ? "bg-ink text-white" : "text-muted hover:bg-line hover:text-ink");
  return (
    <>
      <h1 className="text-2xl">Orders</h1>
      <nav aria-label="Filter by status" className="mt-4 -ml-3">
        <ul role="list" className="flex flex-wrap gap-1">
          <li className="ml-3"><Link href="/seller/orders" aria-current={status ? undefined : "true"} className={tab(!status)}>All</Link></li>
          {(Object.keys(orderLabel) as OrderStatus[]).map((s) => <li key={s}><Link href={`/seller/orders?status=${s}`} aria-current={s === status ? "true" : undefined} className={tab(s === status)}>{s === "PAID" ? "Paid or confirmed" : orderLabel[s]}</Link></li>)}
        </ul>
      </nav>
      {list.items.length === 0
        ? <Empty title={status ? "No orders with this status" : "No orders yet"}>{status ? "Choose another status above." : "Orders appear here as soon as buyers place them."}</Empty>
        : <ul role="list" className="mt-5 panel divide-y divide-line overflow-hidden">
            {list.items.map((o) => (
              <li key={o.id} className="relative grid grid-cols-[minmax(0,1fr)_auto] gap-x-6 gap-y-1 px-4 py-4 hover:bg-canvas sm:px-5 md:grid-cols-[6.5rem_minmax(0,1.2fr)_minmax(0,1fr)_14rem_7rem] md:items-center">
                <Link href={`/seller/orders/${o.id}`} className="font-medium after:absolute after:inset-0 hover:underline">Order {o.id}</Link>
                <p className="min-w-0 max-md:order-3 max-md:col-span-2 [overflow-wrap:anywhere]">{o.customerEmail}</p>
                <p className="num text-sm text-muted max-md:order-4">{dateTime(o.createdAt)}, {plural(o.lines.reduce((n, l) => n + l.quantity, 0), "item")}</p>
                <div className="max-md:order-2"><OrderTag order={o} /></div>
                <p className="num text-right font-semibold max-md:order-5">{money(o.total)}</p>
              </li>
            ))}
          </ul>}
      <Pager page={list.page} totalPages={list.totalPages} href={(p) => `/seller/orders${query({ status, page: p > 1 ? p : undefined })}`} />
    </>
  );
}
