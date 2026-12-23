import { http } from "@/shared/api/http";
import type { PaymentMethod, PaymentStart } from "@/shared/api/types";

export type PaymentOutcome = "cash" | "submitted" | "dismissed";

const strategies: Record<PaymentMethod, (start: PaymentStart, shopName: string) => Promise<PaymentOutcome>> = {
  COD: () => Promise.resolve("cash"),
  // The gateway's code is loaded only when a buyer chooses it.
  RAZORPAY: (start, shopName) => import("./razorpay").then((m) => m.payWithRazorpay(start, shopName)),
};

export async function pay(orderId: number, method: PaymentMethod, shopName: string): Promise<PaymentOutcome> {
  const start = await http<PaymentStart>(`/api/payments/${orderId}/start`, { method: "POST", body: { method } });
  return strategies[method](start, shopName);
}

export const methods: { value: PaymentMethod; label: string; hint: string }[] = [
  { value: "COD", label: "Cash on delivery", hint: "Pay the courier when the parcel arrives." },
  { value: "RAZORPAY", label: "Pay online", hint: "UPI, card or net banking, in a Razorpay window." },
];
