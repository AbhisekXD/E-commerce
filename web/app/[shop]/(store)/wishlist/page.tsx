import type { Metadata } from "next";
import { WishlistView } from "@/features/wishlist";
import { AccountNav } from "@/features/shell";
import { requireBuyer } from "@/shared/server/session";
import { StorePage } from "@/shared/ui";

export const metadata: Metadata = { title: "Wishlist", robots: { index: false } };

export default async function WishlistPage({ params }: { params: Promise<{ shop: string }> }) {
  await requireBuyer((await params).shop, "/wishlist");
  return <StorePage title="Wishlist" nav={<AccountNav />}><WishlistView /></StorePage>;
}
