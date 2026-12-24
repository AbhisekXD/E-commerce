import type { Metadata } from "next";
import { CartView } from "@/features/cart";
import { StorePage } from "@/shared/ui";

export const metadata: Metadata = { title: "Cart", robots: { index: false } };

export default function CartPage() {
  return <StorePage title="Cart"><CartView /></StorePage>;
}
