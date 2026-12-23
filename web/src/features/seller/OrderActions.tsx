"use client";
import { useMutation } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { http } from "@/shared/api/http";
import type { OrderStatus, PaymentMethod } from "@/shared/api/types";
import { orderLabel, Button, ConfirmDialog, toast } from "@/shared/ui";

interface Step { to: OrderStatus; action: string; warning?: string }

const RESTOCK = "The items do not go back on sale by themselves; adjust the stock if you keep them.";
const online: Step = { to: "REFUNDED", action: "Refund", warning: `The payment is sent back to the buyer. ${RESTOCK} This cannot be undone.` };
const cashBack: Step = { to: "REFUNDED", action: "Refund", warning: `Hand the cash back to the buyer yourself; this only records it. ${RESTOCK} This cannot be undone.` };
const callOff: Step = { to: "REFUNDED", action: "Call off order", warning: `No money was collected. The order is closed as refunded. ${RESTOCK} This cannot be undone.` };

/** The same moves the API allows. Money arriving for an online order is only ever recorded by the gateway. */
const nextSteps = (cash: boolean): Record<OrderStatus, Step[]> => ({
  PENDING_PAYMENT: [{ to: "CANCELLED", action: "Cancel order", warning: "The items go back on sale. This cannot be undone." }],
  PAID: [{ to: "SHIPPED", action: "Mark as shipped" }, cash ? callOff : online],
  SHIPPED: [{ to: "DELIVERED", action: cash ? "Delivered and paid" : "Mark as delivered" }],
  DELIVERED: [cash ? cashBack : online],
  CANCELLED: [], EXPIRED: [], REFUNDED: [],
});

export function OrderActions({ orderId, status, paymentMethod }: { orderId: number; status: OrderStatus; paymentMethod: PaymentMethod | null }) {
  const router = useRouter();
  const [asking, setAsking] = useState<Step | null>(null);
  const move = useMutation({
    mutationFn: (s: Step) => http(`/api/admin/orders/${orderId}/status`, { method: "PATCH", body: { status: s.to } }),
    onSuccess: (_r, s) => { toast.ok(`Order ${orderId}: ${orderLabel[s.to].toLowerCase()}`); router.refresh(); },
    onSettled: () => setAsking(null),
  });
  const steps = nextSteps(paymentMethod === "COD")[status];
  if (steps.length === 0) return <p className="text-muted">This order is closed.</p>;
  return (
    <div className="flex flex-wrap gap-3">
      {steps.map((s) => <Button key={s.to} tone={s.warning ? "danger" : "primary"} busy={move.isPending && move.variables.to === s.to} onClick={() => (s.warning ? setAsking(s) : move.mutate(s))}>{s.action}</Button>)}
      <ConfirmDialog open={!!asking} onOpenChange={() => setAsking(null)} title={`${asking?.action ?? ""}?`} description={asking?.warning ?? ""} confirm={asking?.action ?? ""} cancel="Go back"
        busy={move.isPending} onConfirm={() => { if (asking) move.mutate(asking); }} />
    </div>
  );
}
