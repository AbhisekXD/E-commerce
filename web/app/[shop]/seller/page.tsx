import Link from "next/link";
import { redirect } from "next/navigation";
import { RevenueChart } from "@/features/seller";
import type { AdminOrder, InventoryRow, Page, SellerSummary } from "@/shared/api/types";
import { dateTime, money, number, plural } from "@/shared/lib/format";
import { query } from "@/shared/lib/url";
import { sessionApi } from "@/shared/server/api";
import { requireSeller } from "@/shared/server/session";
import { Figures, OrderTag, StockTag } from "@/shared/ui";

export const metadata = { title: "Overview" };
const ROWS = 5;

export default async function SellerHome({ params }: { params: Promise<{ shop: string }> }) {
  const { shop } = await params;
  const session = await requireSeller(shop, "/seller", "orders");
  if (!session.roles.includes("SHOP_ADMIN")) redirect("/seller/orders");
  const [s, orders, low] = await Promise.all([
    sessionApi<SellerSummary>(session, shop, "/api/admin/summary"),
    sessionApi<Page<AdminOrder>>(session, shop, `/api/admin/orders${query({ size: ROWS })}`),
    sessionApi<Page<InventoryRow>>(session, shop, `/api/admin/inventory${query({ lowStock: true, size: ROWS })}`),
  ]);
  const total = s.revenueByDay.reduce((sum, d) => sum + d.revenue, 0);
  const more = "quiet-link inline-flex min-h-6 items-center text-sm";
  const head = "flex flex-wrap items-baseline justify-between gap-x-4 px-5 pt-5 pb-3 sm:px-6";
  return (
    <>
      <h1 className="mb-6 text-2xl">Overview</h1>
      <Figures items={[
        { label: "Revenue today", value: money(s.revenueToday) }, { label: "Orders today", value: number(s.ordersToday) },
        { label: "Orders waiting for payment", value: number(s.pendingOrders), href: "/seller/orders?status=PENDING_PAYMENT" },
        { label: "Variants low or sold out", value: number(s.lowStockVariants), href: "/seller/inventory?lowStock=true" },
      ]} />
      <section aria-labelledby="revenue" className="panel mt-5 p-5 sm:p-6">
        <h2 id="revenue" className="text-lg">Revenue, last {plural(s.revenueByDay.length, "day")}</h2>
        <p className="num text-muted">{money(total)} in total</p>
        <RevenueChart days={s.revenueByDay} />
      </section>
      <div className="mt-5 grid items-start gap-5 xl:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
        <section aria-labelledby="latest" className="panel overflow-hidden">
          <div className={head}><h2 id="latest" className="text-lg">Latest orders</h2><Link href="/seller/orders" className={more}>All orders</Link></div>
          {orders.items.length === 0 ? <p className="px-5 pb-6 text-muted sm:px-6">Orders appear here as soon as buyers place them.</p> : (
            <ul role="list" className="divide-y divide-line border-t border-line">
              {orders.items.slice(0, ROWS).map((o) => (
                <li key={o.id} className="relative grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-5 gap-y-1 px-5 py-3 hover:bg-canvas sm:grid-cols-[minmax(0,1fr)_auto_6rem] sm:px-6">
                  <div className="min-w-0"><Link href={`/seller/orders/${o.id}`} className="font-medium outline-offset-[-3px] after:absolute after:inset-0 hover:underline">Order {o.id}</Link><p className="num truncate text-sm text-muted">{dateTime(o.createdAt)}</p></div>
                  <OrderTag order={o} />
                  <p className="num text-right max-sm:hidden">{money(o.total)}</p>
                </li>
              ))}
            </ul>
          )}
        </section>
        <section aria-labelledby="low" className="panel overflow-hidden">
          <div className={head}><h2 id="low" className="text-lg">Running low</h2><Link href="/seller/inventory?lowStock=true" className={more}>All low stock</Link></div>
          {low.items.length === 0 ? <p className="px-5 pb-6 text-muted sm:px-6">Every variant has enough units.</p> : (
            <ul role="list" className="divide-y divide-line border-t border-line">
              {low.items.slice(0, ROWS).map((r) => (
                <li key={r.variantId} className="flex items-center justify-between gap-4 px-5 py-3 sm:px-6">
                  <div className="min-w-0"><p className="truncate">{r.productName}</p><p className="num truncate text-sm text-muted">{[r.label, `${number(r.available)} left`].filter(Boolean).join(", ")}</p></div>
                  <StockTag status={r.status} />
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>
    </>
  );
}
