import Link from "next/link";
import { notFound } from "next/navigation";
import { OrderActions } from "@/features/seller";
import type { AdminOrder } from "@/shared/api/types";
import { dateTime, money } from "@/shared/lib/format";
import { orNotFound, sessionApi } from "@/shared/server/api";
import { requireSeller } from "@/shared/server/session";
import { cashDue, OrderTag } from "@/shared/ui";

export const metadata = { title: "Order" };

export default async function SellerOrder({ params }: { params: Promise<{ shop: string; id: string }> }) {
  const { shop, id } = await params;
  if (!/^\d{1,18}$/.test(id)) notFound();
  const session = await requireSeller(shop, `/seller/orders/${id}`, "orders");
  const o = await orNotFound(sessionApi<AdminOrder>(session, shop, `/api/admin/orders/${id}`));
  const a = o.shippingAddress;
  return (
    <>
      <p><Link href="/seller/orders" className="quiet-link inline-flex min-h-6 items-center text-muted">All orders</Link></p>
      <header className="mt-3 flex flex-wrap items-center gap-x-4 gap-y-2">
        <h1 className="text-2xl">Order {o.id}</h1><OrderTag order={o} />
        <p className="w-full text-muted [overflow-wrap:anywhere]">{o.customerEmail}, {dateTime(o.createdAt)}</p>
      </header>
      <div className="mt-6"><OrderActions orderId={o.id} status={o.status} paymentMethod={o.paymentMethod} /></div>
      <div className="mt-8 grid gap-5 lg:grid-cols-[minmax(0,1fr)_20rem]">
        <section aria-labelledby="items" className="panel p-5 sm:p-7">
          <h2 id="items" className="text-xl">Items to pack</h2>
          <ul role="list" className="num mt-4 divide-y divide-line border-t border-line">
            {o.lines.map((l) => (
              <li key={l.variantId} className="grid grid-cols-[2.5rem_minmax(0,1fr)_auto] gap-3 py-4">
                <strong>{l.quantity} ×</strong><span><span className="font-semibold">{l.productName}</span><span className="block text-sm text-muted">{l.variantLabel}</span></span><span>{money(Math.round(l.unitPrice * 100) * l.quantity / 100)}</span>
              </li>
            ))}
          </ul>
          <p className="num flex justify-between border-t border-line pt-4 text-lg font-semibold"><span>{cashDue(o) ? "Collect on delivery" : "Total"}</span><span>{money(o.total)}</span></p>
        </section>
        {a && (
          <section aria-labelledby="ship-to" className="panel self-start p-5 sm:p-7">
            <h2 id="ship-to" className="text-xl">Deliver to</h2>
            <address className="mt-3 not-italic [overflow-wrap:anywhere]">
              {[a.fullName, a.line1, a.line2, `${a.city} ${a.pincode}`, a.state].filter(Boolean).map((t, i) => <span key={i} className="block">{t}</span>)}
              <a href={`tel:+91${a.phone}`} className="quiet-link inline-flex min-h-11 items-center">{a.phone}</a>
            </address>
          </section>
        )}
      </div>
    </>
  );
}
