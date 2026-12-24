import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { catalogApi } from "@/features/catalog/server";
import { OrderView, type OrderVisit } from "@/features/orders";
import { AccountNav } from "@/features/shell";
import type { Order } from "@/shared/api/types";
import { first } from "@/shared/lib/url";
import { orNotFound, sessionApi } from "@/shared/server/api";
import { requireBuyer } from "@/shared/server/session";

type Props = { params: Promise<{ shop: string; id: string }>; searchParams: Promise<Record<string, string | string[] | undefined>> };
const visits = new Set(["cash", "submitted", "dismissed", "failed"]);

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  return { title: `Order ${(await params).id}`, robots: { index: false } };
}

export default async function OrderPage({ params, searchParams }: Props) {
  const [{ shop, id }, search] = await Promise.all([params, searchParams]);
  if (!/^\d{1,18}$/.test(id)) notFound();
  const session = await requireBuyer(shop, `/account/orders/${id}`);
  const [order, { name }] = await Promise.all([orNotFound(sessionApi<Order>(session, shop, `/api/orders/${id}`)), catalogApi.shop(shop)]);
  const visit = first(search.payment);
  return <div className="shell pt-7 pb-20 lg:pt-10 lg:pb-28"><AccountNav /><OrderView initial={order} shopName={name} visit={visit && visits.has(visit) ? (visit as OrderVisit) : null} /></div>;
}
