"use client";
import { useMutation } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { http } from "@/shared/api/http";
import type { OrderStatus } from "@/shared/api/types";
import { orderLabel, Button, ConfirmDialog, toast } from "@/shared/ui";

interface Step { to: OrderStatus; action: string; warning?: string }

/** The same moves the API allows. Money arriving for an online order is only ever recorded by the gateway. */
export const nextSteps: Record<OrderStatus, Step[]> = {
  PENDING_PAYMENT: [{ to: "CANCELLED", action: "Cancel order", warning: "The items go back on sale. This cannot be undone." }],
  PAID: [{ to: "SHIPPED", action: "Mark as shipped" }, { to: "REFUNDED", action: "Refund", warning: "The order is marked as refunded. This cannot be undone." }],
  SHIPPED: [{ to: "DELIVERED", action: "Mark as delivered" }],
  DELIVERED: [{ to: "REFUNDED", action: "Refund", warning: "The order is marked as refunded. This cannot be undone." }],
  CANCELLED: [], EXPIRED: [], REFUNDED: [],
};

export function OrderActions({ orderId, status }: { orderId: number; status: OrderStatus }) {
  const router = useRouter();
  const [asking, setAsking] = useState<Step | null>(null);
  const move = useMutation({
    mutationFn: (s: Step) => http(`/api/admin/orders/${orderId}/status`, { method: "PATCH", body: { status: s.to } }),
    onSuccess: (_r, s) => { toast.ok(`Order ${orderId}: ${orderLabel[s.to].toLowerCase()}`); router.refresh(); },
    onSettled: () => setAsking(null),
  });
  const steps = nextSteps[status];
  if (steps.length === 0) return <p className="text-muted">This order is closed.</p>;
  return (
    <div className="flex flex-wrap gap-3">
      {steps.map((s) => <Button key={s.to} tone={s.warning ? "danger" : "primary"} busy={move.isPending && move.variables.to === s.to} onClick={() => (s.warning ? setAsking(s) : move.mutate(s))}>{s.action}</Button>)}
      <ConfirmDialog open={!!asking} onOpenChange={() => setAsking(null)} title={`${asking?.action ?? ""}?`} description={asking?.warning ?? ""} confirm={asking?.action ?? ""} cancel="Go back"
        busy={move.isPending} onConfirm={() => { if (asking) move.mutate(asking); }} />
    </div>
  );
}
