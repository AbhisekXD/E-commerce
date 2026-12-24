import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { JoinShop } from "@/features/auth";
import { catalogApi } from "@/features/catalog/server";
import { first, safeRedirect } from "@/shared/lib/url";
import { getSession } from "@/shared/server/session";
import { SignOutButton } from "@/shared/ui";

export const metadata: Metadata = { title: "Join", robots: { index: false } };

type Props = { params: Promise<{ shop: string }>; searchParams: Promise<Record<string, string | string[] | undefined>> };

export default async function JoinPage({ params, searchParams }: Props) {
  const [{ shop: id }, search] = await Promise.all([params, searchParams]);
  const next = safeRedirect(first(search.next));
  const session = await getSession();
  if (!session) redirect(`/login?next=${encodeURIComponent(`/join?next=${encodeURIComponent(next)}`)}`);
  if (session.tenant) redirect(session.tenant === id ? next : "/no-access");
  const { name } = await catalogApi.shop(id);
  return (
    <div className="shell py-12 lg:py-20"><div className="max-w-xl">
      <h1 className="text-2xl">Join {name}</h1>
      <p className="mt-3 text-lg text-muted">Your account {session.email && <strong className="font-semibold text-ink">{session.email} </strong>}is new here. Joining connects it to {name}, so you can keep a cart and place orders. An account belongs to one shop.</p>
      <div className="mt-7 flex flex-wrap gap-3"><JoinShop shopName={name} next={next} /><SignOutButton /></div>
    </div></div>
  );
}
