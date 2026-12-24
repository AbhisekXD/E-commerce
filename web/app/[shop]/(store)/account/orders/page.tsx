import type { Metadata } from "next";
import { OrderHistory } from "@/features/orders";
import { AccountNav } from "@/features/shell";
import { requireBuyer } from "@/shared/server/session";
import { StorePage } from "@/shared/ui";

export const metadata: Metadata = { title: "Orders", robots: { index: false } };

export default async function OrdersPage({ params }: { params: Promise<{ shop: string }> }) {
  await requireBuyer((await params).shop, "/account/orders");
  return <StorePage title="Orders" nav={<AccountNav />}><OrderHistory /></StorePage>;
}
