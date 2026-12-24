"use client";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Check } from "lucide-react";
import { useCallback, useEffect, useMemo, useState } from "react";
import { useMyStream, type LiveMessage } from "@/features/live";
import { MethodPicker, pay, useMethodChoice, type PaymentOutcome } from "@/features/payments";
import { http } from "@/shared/api/http";
import type { Order, OrderStatus } from "@/shared/api/types";
import { cx } from "@/shared/lib/cx";
import { dateTime, listed, money } from "@/shared/lib/format";
import { Button, cashDue, ConfirmDialog, Notice, OrderTag, toast } from "@/shared/ui";

const CONFIRM_POLL_MS = 3_000;
const CONFIRM_FOR_MS = 60_000;
const steps: { status: OrderStatus; label: string }[] = [
  { status: "PENDING_PAYMENT", label: "Placed" }, { status: "PAID", label: "Paid" },
  { status: "SHIPPED", label: "Shipped" }, { status: "DELIVERED", label: "Delivered" },
];

export type OrderVisit = PaymentOutcome | "failed" | null;

export function OrderView({ initial, shopName, visit }: { initial: Order; shopName: string; visit: OrderVisit }) {
  const qc = useQueryClient();
  const key = useMemo(() => ["orders", initial.id] as const, [initial.id]);
  const [outcome, setOutcome] = useState<OrderVisit>(visit);
  const [slow, setSlow] = useState(false);
  const [asking, setAsking] = useState(false);

  const onMessage = useCallback((m: LiveMessage) => {
    if (m.type === "order" && m.id === initial.id) void qc.invalidateQueries({ queryKey: key });
  }, [qc, key, initial.id]);
  useMyStream("orders", true, onMessage);

  const { data: order } = useQuery({
    queryKey: key, queryFn: () => http<Order>(`/api/orders/${initial.id}`), initialData: initial, meta: { quiet: true },
    // The payment window's own "success" is not trusted: the page waits for the API to say PAID.
    refetchInterval: (q) => (outcome === "submitted" && !slow && q.state.data?.status === "PENDING_PAYMENT" ? CONFIRM_POLL_MS : false),
  });
  const pending = order.status === "PENDING_PAYMENT";
  const confirming = outcome === "submitted" && pending;
  useEffect(() => {
    if (!confirming) return;
    const t = setTimeout(() => setSlow(true), CONFIRM_FOR_MS);
    return () => clearTimeout(t);
  }, [confirming]);

  const cancel = useMutation({
    mutationFn: () => http<Order>(`/api/orders/${order.id}/cancel`, { method: "POST" }),
    onSuccess: (o) => { qc.setQueryData(key, o); toast.ok("Order cancelled"); },
    onSettled: () => { setAsking(false); void qc.invalidateQueries({ queryKey: ["orders"] }); },
  });

  return (
    <>
      <header className="flex flex-wrap items-center gap-x-4 gap-y-2">
        <h1 className="text-2xl">Order {order.id}</h1>
        <span aria-live="polite"><OrderTag order={order} /></span>
        <p className="w-full text-muted">Placed {dateTime(order.createdAt)}</p>
      </header>

      <div className="mt-6 max-w-3xl space-y-4">
        {cashDue(order) && <Notice tone="ok">{outcome === "cash" && "Order placed. "}Keep {money(order.total)} ready for the courier.</Notice>}
        {pending && !confirming && <Notice tone="warn">This order is not paid yet. Choose how to pay to confirm it; unpaid orders expire and the items go back on sale.</Notice>}
        {confirming && !slow && <Notice tone="brand">Confirming your payment. This usually takes a few seconds.</Notice>}
        {confirming && slow && <Notice tone="warn">The bank has not confirmed the payment yet. Do not pay again; this page updates when the confirmation arrives.</Notice>}
        {outcome === "submitted" && order.status === "PAID" && <Notice tone="ok">Payment received. Thank you.</Notice>}
        {order.status === "EXPIRED" && <Notice>This order expired because it was not paid in time. The items went back on sale.</Notice>}
      </div>

      <Progress order={order} />

      <div className="mt-10 grid gap-x-14 gap-y-10 lg:grid-cols-[minmax(0,1fr)_23rem]">
        <section aria-labelledby="items" className="min-w-0">
          <h2 id="items" className="text-xl">Items</h2>
          <ul role="list" className="num mt-4 divide-y divide-line border-y border-line">
            {order.lines.map((l) => (
              <li key={l.variantId} className="flex justify-between gap-4 py-4">
                <span className="min-w-0"><span className="font-semibold">{l.productName}</span><span className="block text-sm text-muted">{listed(l.variantLabel, `${l.quantity} × ${money(l.unitPrice)}`)}</span></span>
                <span>{money((Math.round(l.unitPrice * 100) * l.quantity) / 100)}</span>
              </li>
            ))}
          </ul>
          <p className="num mt-4 flex justify-between text-lg font-semibold"><span>Total</span><span>{money(order.total)}</span></p>
        </section>
        {/* An unpaid order needs one thing from the buyer, so on a phone that comes before the item list. */}
        <div className={cx("space-y-8 self-start rounded-lg bg-canvas p-5 sm:p-7", pending && !confirming && "max-lg:order-first")}>
          {pending && !confirming && <PayPanel order={order} shopName={shopName} onOutcome={(o) => { setOutcome(o); void qc.invalidateQueries({ queryKey: ["orders"] }); }} />}
          {order.shippingAddress && (
            <section aria-labelledby="deliver-to">
              <h2 id="deliver-to" className="text-xl">Deliver to</h2>
              <address className="mt-3 not-italic">
                {[order.shippingAddress.fullName, order.shippingAddress.line1, order.shippingAddress.line2,
                  `${order.shippingAddress.city} ${order.shippingAddress.pincode}`, order.shippingAddress.state, order.shippingAddress.phone]
                  .filter(Boolean).map((t, i) => <span key={i} className="block">{t}</span>)}
              </address>
            </section>
          )}
          {pending && !confirming && <Button tone="danger" onClick={() => setAsking(true)}>Cancel order</Button>}
        </div>
      </div>
      <ConfirmDialog open={asking} onOpenChange={setAsking} title={`Cancel order ${order.id}?`} busy={cancel.isPending}
        description="The items go back on sale. A cancelled order cannot be reopened." confirm="Cancel order" cancel="Keep order" onConfirm={() => cancel.mutate()} />
    </>
  );
}

function PayPanel({ order, shopName, onOutcome }: { order: Order; shopName: string; onOutcome: (o: OrderVisit) => void }) {
  const { method, setMethod } = useMethodChoice();
  const start = useMutation({
    mutationFn: () => (method ? pay(order.id, method, shopName) : Promise.reject(new Error("No payment method"))),
    onSuccess: (o) => { onOutcome(o); if (o === "dismissed") toast.error("Payment was not completed. The order is still waiting."); },
  });
  return (
    <section aria-labelledby="pay">
      <h2 id="pay" className="mb-4 text-xl">Pay {money(order.total)}</h2>
      <MethodPicker value={method} onChange={setMethod} />
      <Button className="mt-4 w-full" busy={start.isPending} disabled={!method} onClick={() => start.mutate()}>{method === "COD" ? "Choose cash on delivery" : "Pay now"}</Button>
    </section>
  );
}

function Progress({ order }: { order: Order }) {
  const at = steps.findIndex((s) => s.status === order.status);
  if (at < 0) return null;
  return (
    <ol className="mt-8 grid max-w-3xl grid-cols-4" aria-label="Order progress">
      {steps.map((s, i) => (
        <li key={s.status} aria-current={i === at ? "step" : undefined} className="relative">
          {i < steps.length - 1 && <span aria-hidden className={cx("absolute top-3 left-0 h-0.5 w-full", i < at ? "bg-brand" : "bg-line")} />}
          <span aria-hidden className={cx("relative grid size-6 place-items-center rounded-full", i <= at ? "bg-brand text-white" : "border-2 border-field bg-white")}>
            {i <= at && <Check className="size-4" />}
          </span>
          <span className={cx("mt-2 block text-sm", i <= at ? "font-semibold" : "text-muted")}>{s.status === "PAID" && order.paymentMethod === "COD" ? "Confirmed" : s.label}<span className="sr-only">{i <= at ? ", done" : ", not yet"}</span></span>
        </li>
      ))}
    </ol>
  );
}
