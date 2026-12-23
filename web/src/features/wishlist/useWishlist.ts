"use client";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isBuyer, useUser } from "@/features/auth";
import { cartKey } from "@/features/cart";
import { http } from "@/shared/api/http";
import type { Cart, WishlistItem } from "@/shared/api/types";
import { toast } from "@/shared/ui";

export const wishlistKey = ["wishlist"] as const;

export function useWishlist() {
  const qc = useQueryClient();
  const user = useUser();
  const list = useQuery({ queryKey: wishlistKey, queryFn: () => http<WishlistItem[]>("/api/wishlist"), enabled: isBuyer(user), meta: { quiet: true } });
  const has = (variantId: number) => !!list.data?.some((i) => i.variantId === variantId);

  const save = useMutation({
    mutationFn: (variantId: number) => http<WishlistItem[]>(`/api/wishlist/${variantId}`, { method: "PUT" }),
    onSuccess: (items) => { qc.setQueryData(wishlistKey, items); toast.ok("Saved to wishlist", { href: "/wishlist", label: "View wishlist" }); },
  });
  const remove = useMutation({
    mutationFn: (variantId: number) => http(`/api/wishlist/${variantId}`, { method: "DELETE" }),
    onSuccess: (_r, id) => {
      qc.setQueryData<WishlistItem[]>(wishlistKey, (l) => l?.filter((i) => i.variantId !== id));
      toast.ok("Removed from wishlist");
    },
  });
  const move = useMutation({
    mutationFn: (variantId: number) => http<Cart>(`/api/wishlist/${variantId}/move-to-cart`, { method: "POST" }),
    onSuccess: (cart, id) => {
      qc.setQueryData(cartKey, cart);
      qc.setQueryData<WishlistItem[]>(wishlistKey, (l) => l?.filter((i) => i.variantId !== id));
      toast.ok("Moved to cart", { href: "/cart", label: "View cart" });
    },
  });
  return {
    list, has, save, remove, move,
    pending: save.isPending || remove.isPending,
    toggle: (variantId: number) => (has(variantId) ? remove : save).mutate(variantId),
  };
}
