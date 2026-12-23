import { CreateShop, planLabel, ToggleShop } from "@/features/platform";
import type { Page, PlatformShop } from "@/shared/api/types";
import { date } from "@/shared/lib/format";
import { pageNumber, query } from "@/shared/lib/url";
import { sessionApi } from "@/shared/server/api";
import { requirePlatform } from "@/shared/server/session";
import { Empty, Pager, Tag } from "@/shared/ui";

export const metadata = { title: "Shops" };

export default async function Shops({ searchParams }: { searchParams: Promise<Record<string, string | string[] | undefined>> }) {
  const session = await requirePlatform("/platform/shops");
  const list = await sessionApi<Page<PlatformShop>>(session, null, `/api/platform/tenants${query({ page: pageNumber((await searchParams).page), size: 20 })}`);
  return (
    <>
      <div className="flex flex-wrap items-center justify-between gap-4"><h1 className="text-2xl">Shops</h1><CreateShop /></div>
      {list.items.length === 0
        ? <Empty title="No shops yet">Create the first shop to get started.</Empty>
        : <ul role="list" className="mt-6 divide-y divide-line border-y border-line">
            {list.items.map((s) => (
              <li key={s.id} className="grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-6 gap-y-1 py-4 md:grid-cols-[minmax(0,1fr)_7rem_9rem_6rem_5.5rem]">
                <div className="min-w-0"><h2 className="text-base [font-stretch:100%] [overflow-wrap:anywhere]">{s.name}</h2><p className="text-sm text-muted">{s.slug}</p></div>
                <p className="max-md:hidden">{planLabel(s.plan)}</p>
                <p className="num text-sm text-muted max-md:order-last max-md:col-span-2"><span className="md:hidden">{planLabel(s.plan)} plan, since </span>{date(s.createdAt)}</p>
                <div className="max-md:order-3"><Tag tone={s.status === "ACTIVE" ? "ok" : "neutral"}>{s.status === "ACTIVE" ? "Open" : "Closed"}</Tag></div>
                <div className="justify-self-end"><ToggleShop shop={s} /></div>
              </li>
            ))}
          </ul>}
      <Pager page={list.page} totalPages={list.totalPages} href={(p) => `/platform/shops${query({ page: p > 1 ? p : undefined })}`} />
    </>
  );
}
