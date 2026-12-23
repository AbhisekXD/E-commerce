import type { PaymentStart } from "@/shared/api/types";

interface RazorpayOptions {
  key: string; order_id: string; amount: number; currency: string; name: string;
  handler: () => void; modal: { ondismiss: () => void }; theme: { color: string };
}
declare global {
  interface Window { Razorpay?: new (options: RazorpayOptions) => { open: () => void } }
}

const SDK = "https://checkout.razorpay.com/v1/checkout.js";

function loadSdk(): Promise<void> {
  if (window.Razorpay) return Promise.resolve();
  return new Promise((resolve, reject) => {
    const s = document.createElement("script");
    s.src = SDK;
    s.onload = () => resolve();
    s.onerror = () => { s.remove(); reject(new Error("The payment window could not be loaded")); };
    document.head.append(s);
  });
}

/** "submitted" only means the buyer finished the window. The order counts as paid when the API says so. */
export async function payWithRazorpay(start: PaymentStart, shopName: string): Promise<"submitted" | "dismissed"> {
  const { publicKey, gatewayRef } = start;
  if (!publicKey || !gatewayRef) throw new Error("Online payment is not set up for this shop");
  await loadSdk();
  const { Razorpay } = window;
  if (!Razorpay) throw new Error("The payment window could not be loaded");
  return new Promise((resolve) => {
    new Razorpay({
      key: publicKey, order_id: gatewayRef, amount: start.amountMinor, currency: start.currency, name: shopName,
      theme: { color: getComputedStyle(document.documentElement).getPropertyValue("--brand").trim() },
      handler: () => resolve("submitted"), modal: { ondismiss: () => resolve("dismissed") },
    }).open();
  });
}
