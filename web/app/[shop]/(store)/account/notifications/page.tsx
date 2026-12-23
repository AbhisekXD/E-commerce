import type { Metadata } from "next";
import { NotificationList } from "@/features/notifications";
import { requireBuyer } from "@/shared/server/session";

export const metadata: Metadata = { title: "Notifications", robots: { index: false } };

export default async function NotificationsPage({ params }: { params: Promise<{ shop: string }> }) {
  await requireBuyer((await params).shop, "/account/notifications");
  return <div className="max-w-3xl"><h1 className="mb-7 text-2xl">Notifications</h1><NotificationList /></div>;
}
