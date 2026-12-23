import type { Metadata } from "next";
import type { ReactNode } from "react";
import { catalogApi } from "@/features/catalog/server";
import { DeskShell, type DeskLink } from "@/features/shell";
import { requireSeller } from "@/shared/server/session";

export const metadata: Metadata = { robots: { index: false } };

const daily: DeskLink[] = [
  { href: "/seller/orders", label: "Orders", icon: "orders" },
  { href: "/seller/inventory", label: "Stock", icon: "inventory" },
];
const owner: DeskLink[] = [
  { href: "/seller", label: "Overview", icon: "summary" }, ...daily,
  { href: "/seller/products", label: "Products", icon: "products" },
  { href: "/seller/categories", label: "Categories", icon: "categories" },
];

/** The layout only shapes the menu. Every page checks the role again, because a layout is not re-run on navigation. */
export default async function SellerLayout({ children, params }: { children: ReactNode; params: Promise<{ shop: string }> }) {
  const { shop } = await params;
  const session = await requireSeller(shop, "/seller", "orders");
  const { name } = await catalogApi.shop(shop);
  return (
    <DeskShell title={name} subtitle="Seller desk" links={session.roles.includes("SHOP_ADMIN") ? owner : daily} back={{ href: "/", label: "View shop" }}>
      {children}
    </DeskShell>
  );
}
