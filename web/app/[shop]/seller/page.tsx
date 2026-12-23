import Link from "next/link";
import { redirect } from "next/navigation";
import { RevenueChart } from "@/features/seller";
import type { SellerSummary } from "@/shared/api/types";
import { money, number, plural } from "@/shared/lib/format";
import { sessionApi } from "@/shared/server/api";
import { requireSeller } from "@/shared/server/session";

export const metadata = { title: "Overview" };

export default async function SellerHome({ params }: { params: Promise<{ shop: string }> }) {
  const { shop } = await params;
  const session = await requireSeller(shop, "/seller", "orders");
  if (!session.roles.includes("SHOP_ADMIN")) redirect("/seller/orders");
  const s = await sessionApi<SellerSummary>(session, shop, "/api/admin/summary");
  const total = s.revenueByDay.reduce((sum, d) => sum + d.revenue, 0);
  const todo = "flex min-h-14 items-center justify-between gap-4 border-b border-line py-3 hover:underline hover:underline-offset-4";
  return (
    <>
      <h1 className="text-2xl">Overview</h1>
      <p className="num mt-3 text-lg">Today: <strong>{money(s.revenueToday)}</strong> from <strong>{plural(s.ordersToday, "order")}</strong>.</p>
      <div className="mt-10 grid gap-x-14 gap-y-12 xl:grid-cols-[minmax(0,1fr)_19rem]">
        <section aria-labelledby="revenue">
          <h2 id="revenue" className="text-xl">Revenue, last {plural(s.revenueByDay.length, "day")}</h2>
          <p className="num mt-1 text-muted">{money(total)} in total</p>
          <RevenueChart days={s.revenueByDay} />
        </section>
        <section aria-labelledby="todo">
          <h2 id="todo" className="mb-2 text-xl">Needs attention</h2>
          <Link href="/seller/orders?status=PENDING_PAYMENT" className={todo}><span>Orders waiting for payment</span><strong className="num">{number(s.pendingOrders)}</strong></Link>
          <Link href="/seller/inventory?lowStock=true" className={todo}><span>Variants low or sold out</span><strong className="num">{number(s.lowStockVariants)}</strong></Link>
        </section>
      </div>
    </>
  );
}
