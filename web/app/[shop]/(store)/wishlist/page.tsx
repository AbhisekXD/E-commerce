import type { Metadata } from "next";
import { WishlistView } from "@/features/wishlist";
import { requireBuyer } from "@/shared/server/session";

export const metadata: Metadata = { title: "Wishlist", robots: { index: false } };

export default async function WishlistPage({ params }: { params: Promise<{ shop: string }> }) {
  await requireBuyer((await params).shop, "/wishlist");
  return <><h1 className="mb-7 text-2xl">Wishlist</h1><WishlistView /></>;
}
