import type { Metadata } from "next";
import { OrderHistory } from "@/features/orders";
import { requireBuyer } from "@/shared/server/session";

export const metadata: Metadata = { title: "Orders", robots: { index: false } };

export default async function OrdersPage({ params }: { params: Promise<{ shop: string }> }) {
  await requireBuyer((await params).shop, "/account/orders");
  return <><h1 className="mb-7 text-2xl">Orders</h1><OrderHistory /></>;
}
