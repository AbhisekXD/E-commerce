import { useQuery } from "@tanstack/react-query";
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

const texts: { value: PaymentMethod; label: string; hint: string }[] = [
  { value: "COD", label: "Cash on delivery", hint: "Pay the courier when the parcel arrives." },
  { value: "RAZORPAY", label: "Pay online", hint: "UPI, card or net banking, in a Razorpay window." },
];

/** What this shop can take right now, in the order the app lists it. A method this version does not know is left out. */
export function useMethods(enabled = true) {
  return useQuery({
    queryKey: ["payment-methods"], queryFn: () => http<string[]>("/api/payments/methods"), enabled, staleTime: 5 * 60_000, meta: { quiet: true },
    select: (offered) => texts.filter((m) => offered.includes(m.value)),
  });
}
