"use client";
import { useInfiniteQuery } from "@tanstack/react-query";
import Link from "next/link";
import { errorText } from "@/shared/api/errors";
import { http } from "@/shared/api/http";
import type { Order } from "@/shared/api/types";
import { date, money, plural } from "@/shared/lib/format";
import { query } from "@/shared/lib/url";
import { Button, buttonClass, Empty, Notice, OrderTag, Skeletons } from "@/shared/ui";

const LIMIT = 10;

export function OrderHistory() {
  const orders = useInfiniteQuery({
    queryKey: ["orders", "history"],
    queryFn: ({ pageParam }) => http<Order[]>(`/api/orders${query({ limit: LIMIT, before: pageParam?.createdAt, beforeId: pageParam?.id })}`),
    initialPageParam: null as Pick<Order, "id" | "createdAt"> | null,
    getNextPageParam: (last) => (last.length === LIMIT ? last.at(-1) : undefined),
    meta: { quiet: true },
  });
  if (orders.isError) return <Notice tone="danger">{errorText(orders.error)} <button type="button" className="quiet-link" onClick={() => void orders.refetch()}>Load orders again</button></Notice>;
  if (!orders.data) return <Skeletons rows={4} className="h-20" />;
  const all = orders.data.pages.flat();
  if (all.length === 0) return <Empty title="No orders yet" action={<Link href="/" className={buttonClass()}>Browse products</Link>}>Orders you place appear here with their status.</Empty>;
  return (
    <>
      <ul role="list" className="divide-y divide-line border-y border-line">
        {all.map((o) => (
          <li key={o.id} className="relative grid gap-x-6 gap-y-1 py-5 hover:bg-plate/50 sm:grid-cols-[minmax(0,1fr)_auto_7rem] sm:items-center">
            <div className="min-w-0">
              <h2 className="text-base font-semibold [font-stretch:100%]"><Link href={`/account/orders/${o.id}`} className="after:absolute after:inset-0 hover:underline">Order {o.id}</Link></h2>
              <p className="text-sm text-muted">{date(o.createdAt)}, {plural(o.lines.reduce((n, l) => n + l.quantity, 0), "item")}</p>
              <p className="truncate text-sm text-muted">{o.lines.map((l) => l.productName).join(", ")}</p>
            </div>
            <div><OrderTag status={o.status} /></div>
            <p className="num font-semibold sm:text-right">{money(o.total)}</p>
          </li>
        ))}
      </ul>
      {orders.hasNextPage && <Button tone="secondary" className="mt-6" busy={orders.isFetchingNextPage} onClick={() => void orders.fetchNextPage()}>Show older orders</Button>}
    </>
  );
}
