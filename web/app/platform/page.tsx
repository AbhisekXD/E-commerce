import Link from "next/link";
import type { Page, PlatformShop, PlatformSummary } from "@/shared/api/types";
import { date, money, number } from "@/shared/lib/format";
import { sessionApi } from "@/shared/server/api";
import { requirePlatform } from "@/shared/server/session";
import { buttonClass, Figures, Tag } from "@/shared/ui";

export default async function PlatformHome() {
  const session = await requirePlatform("/platform");
  const [s, shops] = await Promise.all([
    sessionApi<PlatformSummary>(session, null, "/api/platform/summary"),
    sessionApi<Page<PlatformShop>>(session, null, "/api/platform/tenants?page=0&size=5"),
  ]);
  return (
    <>
      <div className="mb-6 flex flex-wrap items-center justify-between gap-4"><h1 className="text-2xl">Overview</h1><Link href="/platform/shops" className={buttonClass()}>Manage shops</Link></div>
      <Figures items={[
        { label: "Open shops", value: `${number(s.activeShops)} of ${number(s.shops)}` },
        { label: "Orders today, all shops", value: number(s.ordersToday) }, { label: "Revenue today, all shops", value: money(s.revenueToday) },
      ]} />
      {shops.items.length > 0 && (
        <section aria-labelledby="shops" className="panel mt-5 overflow-hidden">
          <h2 id="shops" className="px-5 pt-5 pb-3 text-lg sm:px-6">Shops</h2>
          <ul role="list" className="divide-y divide-line border-t border-line">
            {shops.items.map((x) => (
              <li key={x.id} className="flex items-center justify-between gap-4 px-5 py-3 sm:px-6">
                <div className="min-w-0"><p className="truncate font-medium">{x.name}</p><p className="num text-sm text-muted">{x.slug}, since {date(x.createdAt)}</p></div>
                <Tag tone={x.status === "ACTIVE" ? "ok" : "neutral"}>{x.status === "ACTIVE" ? "Open" : "Closed"}</Tag>
              </li>
            ))}
          </ul>
        </section>
      )}
    </>
  );
}
