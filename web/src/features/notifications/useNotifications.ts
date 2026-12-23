"use client";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useCallback } from "react";
import { isBuyer, useUser } from "@/features/auth";
import { useMyStream, type LiveMessage } from "@/features/live";
import { http } from "@/shared/api/http";
import type { Notification, Page } from "@/shared/api/types";
import { safeRedirect } from "@/shared/lib/url";
import { toast } from "@/shared/ui";

const key = ["notifications"] as const;

export function useNotifications(page = 0) {
  const user = useUser();
  return useQuery({
    queryKey: [...key, page], queryFn: () => http<Page<Notification>>(`/api/notifications?page=${page}&size=20`),
    enabled: isBuyer(user), meta: { quiet: true },
  });
}

/** One stream for the whole site, opened after sign-in. */
export function useNotificationStream() {
  const qc = useQueryClient();
  const buyer = isBuyer(useUser());
  const onMessage = useCallback((m: LiveMessage) => {
    if (m.type !== "notification") return;
    const { title, link } = m.data;
    if (typeof title === "string") {
      toast.ok(title, { href: typeof link === "string" ? safeRedirect(link, "/account/notifications") : "/account/notifications", label: "View" });
    }
    void qc.invalidateQueries({ queryKey: key });
  }, [qc]);
  useMyStream("notifications", buyer, onMessage);
}

export function useMarkRead() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => http(`/api/notifications/${id}/read`, { method: "POST" }),
    onSuccess: () => qc.invalidateQueries({ queryKey: key }),
  });
}
