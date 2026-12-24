import type { Metadata } from "next";
import { catalogApi } from "@/features/catalog/server";
import { CheckoutForm } from "@/features/checkout";
import { requireBuyer } from "@/shared/server/session";
import { StorePage } from "@/shared/ui";

export const metadata: Metadata = { title: "Check out", robots: { index: false } };

export default async function CheckoutPage({ params }: { params: Promise<{ shop: string }> }) {
  const { shop } = await params;
  const session = await requireBuyer(shop, "/checkout");
  const { name } = await catalogApi.shop(shop);
  return <StorePage title="Check out"><CheckoutForm shopName={name} defaultName={session.name ?? ""} /></StorePage>;
}
