import type { Metadata } from "next";
import { CartView } from "@/features/cart";

export const metadata: Metadata = { title: "Cart", robots: { index: false } };

export default function CartPage() {
  return <><h1 className="mb-7 text-2xl">Cart</h1><CartView /></>;
}
