import type { Metadata } from "next";
import { notFound } from "next/navigation";
import type { ReactNode } from "react";
import { z } from "zod";
import { catalogApi } from "@/features/catalog/server";
import { shopBrand } from "@/shared/lib/theme";

interface Props { params: Promise<{ shop: string }> }

/** Nothing is built ahead; each page is made on its first visit and then kept per shop. */
export const generateStaticParams = () => [];

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const { shop } = await params;
  if (!z.uuid().safeParse(shop).success) return {};
  const { name } = await catalogApi.shop(shop);
  return { title: { default: name, template: `%s, ${name}` }, applicationName: name };
}

export default async function ShopLayout({ children, params }: Props & { children: ReactNode }) {
  const { shop } = await params;
  if (!z.uuid().safeParse(shop).success) notFound();
  const brand = shopBrand(await catalogApi.shop(shop));
  return <>{brand && <style>{`:root{--brand:${brand}}`}</style>}{children}</>;
}
