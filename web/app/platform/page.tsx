import Link from "next/link";
import type { PlatformSummary } from "@/shared/api/types";
import { money, number } from "@/shared/lib/format";
import { sessionApi } from "@/shared/server/api";
import { requirePlatform } from "@/shared/server/session";
import { buttonClass } from "@/shared/ui";

export default async function PlatformHome() {
  const session = await requirePlatform("/platform");
  const s = await sessionApi<PlatformSummary>(session, null, "/api/platform/summary");
  const facts = [
    ["Open shops", `${number(s.activeShops)} of ${number(s.shops)}`], ["Orders today, all shops", number(s.ordersToday)], ["Revenue today, all shops", money(s.revenueToday)],
  ];
  return (
    <>
      <h1 className="text-2xl">Overview</h1>
      <dl className="mt-6 max-w-2xl divide-y divide-line border-y border-line">
        {facts.map(([k, v]) => <div key={k} className="flex flex-wrap items-baseline justify-between gap-x-6 py-4"><dt>{k}</dt><dd className="num text-xl font-semibold">{v}</dd></div>)}
      </dl>
      <Link href="/platform/shops" className={buttonClass("primary", "mt-8")}>Manage shops</Link>
    </>
  );
}
