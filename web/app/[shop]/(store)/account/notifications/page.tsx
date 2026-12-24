import type { Metadata } from "next";
import { NotificationList } from "@/features/notifications";
import { AccountNav } from "@/features/shell";
import { requireBuyer } from "@/shared/server/session";
import { StorePage } from "@/shared/ui";

export const metadata: Metadata = { title: "Notifications", robots: { index: false } };

export default async function NotificationsPage({ params }: { params: Promise<{ shop: string }> }) {
  await requireBuyer((await params).shop, "/account/notifications");
  return <StorePage title="Notifications" nav={<AccountNav />}><NotificationList /></StorePage>;
}
