"use client";
import { useMutation } from "@tanstack/react-query";
import { http } from "@/shared/api/http";
import { request } from "@/shared/api/request";
import { Button } from "@/shared/ui";

/** A new account belongs to no shop. Joining stores the shop on the account; new tokens then carry it. */
export function JoinShop({ shopName, next }: { shopName: string; next: string }) {
  const join = useMutation({
    mutationFn: async () => {
      await http("/api/me/join", { method: "POST" });
      await request("/api/session", { method: "POST" });
    },
    onSuccess: () => window.location.assign(next),
  });
  return <Button busy={join.isPending || join.isSuccess} onClick={() => join.mutate()}>Join {shopName}</Button>;
}
