import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { ProductGrid, ProductView } from "@/features/catalog";
import { catalogApi, productJsonLd } from "@/features/catalog/server";
import { ApiError } from "@/shared/api/errors";
import { Crumbs } from "@/shared/ui";

type Props = { params: Promise<{ shop: string; slug: string }> };
export const revalidate = 600;
const ROW = 4;
export const generateStaticParams = () => [];

async function load(shop: string, slug: string) {
  try { return await catalogApi.product(shop, slug); }
  catch (e) { if (e instanceof ApiError && e.code === "RESOURCE_NOT_FOUND") notFound(); throw e; }
}

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const { shop, slug } = await params;
  const p = await load(shop, slug);
  const image = p.content?.images?.[0] ?? Object.values(p.content?.imagesByOptionValue ?? {})[0]?.[0];
  return { title: p.name, description: p.content?.description?.slice(0, 155) ?? null, ...(image && { openGraph: { images: [image] } }) };
}

export default async function ProductRoute({ params }: Props) {
  const { shop, slug } = await params;
  const [page, categories] = await Promise.all([load(shop, slug), catalogApi.categories(shop)]);
  const category = categories.find((c) => c.id === page.categoryId);
  const attributes = Object.entries(page.content?.attributes ?? {});
  const others = async (within?: number) => (await catalogApi.products(shop, { ...(within && { category: within }), size: ROW + 1, sort: "newest" })).items.filter((p) => p.id !== page.id).slice(0, ROW);
  const same = category ? await others(category.id) : [];
  // A category too small to fill the row gives way to the whole shop.
  const more = category && same.length === ROW ? { title: `More from ${category.name}`, link: `See all of ${category.name}`, href: `/c/${category.id}`, items: same }
    : { title: "More from the shop", link: "See all products", href: "/search", items: await others() };
  const description = page.content?.description;
  return (
    <>
      <ProductView page={page} shopId={shop}
        crumbs={<Crumbs trail={[{ href: "/", label: "Home" }, ...(category ? [{ href: `/c/${category.id}`, label: category.name }] : [])]} here={page.name} />}
        about={(!!description || attributes.length > 0) && (
          <section aria-labelledby="about" className="mt-9 border-t border-line pt-6">
            <h2 id="about" className="text-lg">About this product</h2>
            {description && <p className="mt-2 whitespace-pre-line">{description}</p>}
            {attributes.length > 0 && (
              <dl className="mt-5">
                {attributes.map(([k, v]) => <div key={k} className="grid grid-cols-[7rem_minmax(0,1fr)] gap-x-5 border-t border-line py-2.5"><dt className="text-muted">{k}</dt><dd>{v}</dd></div>)}
              </dl>
            )}
          </section>
        )}>
        {more.items.length > 0 && (
          <section aria-labelledby="more" className="shell pb-20 lg:pb-28">
            <div className="border-t border-line pt-10 lg:pt-12">
              <div className="mb-6 flex flex-wrap items-baseline justify-between gap-x-6 gap-y-2"><h2 id="more" className="text-2xl">{more.title}</h2><Link href={more.href} className="quiet-link inline-flex min-h-6 items-center">{more.link}</Link></div>
              <ProductGrid products={more.items} />
            </div>
          </section>
        )}
      </ProductView>
      <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: productJsonLd(page) }} />
    </>
  );
}
