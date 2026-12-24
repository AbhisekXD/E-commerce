"use client";
import { useMutation } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { http } from "@/shared/api/http";
import type { OrderStatus, PaymentMethod } from "@/shared/api/types";
import { orderLabel, Button, ConfirmDialog, toast } from "@/shared/ui";

/** `returned`: the goods were with the buyer, so the seller says whether they can be sold again. */
interface Step { to: OrderStatus; action: string; warning?: string; returned?: boolean }

const callOff: Step = { to: "CANCELLED", action: "Cancel order", warning: "No money was collected. The items go back on sale. This cannot be undone." };
const unsent: Step = { to: "REFUNDED", action: "Refund", warning: "The payment is sent back to the buyer and the items go back on sale. This cannot be undone." };
const online: Step = { to: "REFUNDED", action: "Refund", warning: "The payment is sent back to the buyer. This cannot be undone.", returned: true };
const cashBack: Step = { to: "REFUNDED", action: "Refund", warning: "Hand the cash back to the buyer yourself; this only records it. This cannot be undone.", returned: true };

/** The same moves the API allows. Money arriving for an online order is only ever recorded by the gateway. */
const nextSteps = (cash: boolean): Record<OrderStatus, Step[]> => ({
  PENDING_PAYMENT: [{ to: "CANCELLED", action: "Cancel order", warning: "The items go back on sale. This cannot be undone." }],
  PAID: [{ to: "SHIPPED", action: "Mark as shipped" }, cash ? callOff : unsent],
  SHIPPED: [{ to: "DELIVERED", action: cash ? "Delivered and paid" : "Mark as delivered" }],
  DELIVERED: [cash ? cashBack : online],
  CANCELLED: [], EXPIRED: [], REFUNDED: [],
});

export function OrderActions({ orderId, status, paymentMethod }: { orderId: number; status: OrderStatus; paymentMethod: PaymentMethod | null }) {
  const router = useRouter();
  const [asking, setAsking] = useState<Step | null>(null);
  const [restock, setRestock] = useState(true);
  const move = useMutation({
    mutationFn: (s: Step) => http(`/api/admin/orders/${orderId}/status`, { method: "PATCH", body: { status: s.to, ...(s.returned && { restock }) } }),
    onSuccess: (_r, s) => { toast.ok(`Order ${orderId}: ${orderLabel[s.to].toLowerCase()}`); router.refresh(); },
    onSettled: () => setAsking(null),
  });
  const steps = nextSteps(paymentMethod === "COD")[status];
  if (steps.length === 0) return <p className="text-muted">This order is closed.</p>;
  return (
    <div className="flex flex-wrap gap-3">
      {steps.map((s) => <Button key={s.to} tone={s.warning ? "danger" : "primary"} busy={move.isPending && move.variables.to === s.to} onClick={() => (s.warning ? setAsking(s) : move.mutate(s))}>{s.action}</Button>)}
      <ConfirmDialog open={!!asking} onOpenChange={() => setAsking(null)} title={`${asking?.action ?? ""}?`} description={asking?.warning ?? ""} confirm={asking?.action ?? ""} cancel="Go back"
        busy={move.isPending} onConfirm={() => { if (asking) move.mutate(asking); }}>
        {asking?.returned && <label className="flex min-h-11 items-center gap-3 font-medium"><input type="checkbox" className="size-5" checked={restock} onChange={(e) => setRestock(e.target.checked)} />The items came back and can be sold again</label>}
      </ConfirmDialog>
    </div>
  );
}
