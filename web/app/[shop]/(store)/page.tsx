import Link from "next/link";
import { ProductGrid } from "@/features/catalog";
import { catalogApi } from "@/features/catalog/server";
import type { ProductCard } from "@/shared/api/types";
import { cx } from "@/shared/lib/cx";
import { plural, priceRange } from "@/shared/lib/format";
import { shopTagline } from "@/shared/lib/theme";
import { buttonClass, Empty, Plate } from "@/shared/ui";

export const revalidate = 60;
/** Allows this page to be cached per shop (see README for what Next.js 15 does with it). Pages that read the session must not say this. */
export const generateStaticParams = () => [];
const ROW = 4;
const SHELVES = 6;

export default async function Home({ params }: { params: Promise<{ shop: string }> }) {
  const { shop: id } = await params;
  const [shop, categories, latest] = await Promise.all([
    catalogApi.shop(id), catalogApi.categories(id), catalogApi.products(id, { size: 2 + 2 * ROW, sort: "newest" }),
  ]);
  const tagline = shopTagline(shop);
  const [lead, second] = latest.items;
  if (!lead) return <div className="shell py-12"><Empty level="h1" title={shop.name}>{tagline && <p className="mb-2">{tagline}</p>}The first products are on their way. Come back soon.</Empty></div>;

  // Each category shows a photo that is not already at the top of the page, when it has one.
  const shelves = (await Promise.all(categories.slice(0, SHELVES).map(async (c) => {
    const { items, totalItems } = await catalogApi.products(id, { category: c.id, size: 4, sort: "newest" });
    const face = items.find((p) => p.imageUrl && p.id !== lead.id && p.id !== second?.id) ?? items.find((p) => p.imageUrl) ?? items[0];
    return face ? [{ ...c, photo: await otherPhoto(id, face), totalItems }] : [];
  }))).flat();
  // Whole rows only, so the page does not end on a single product.
  const rest = latest.items.slice(2);
  const arrivals = rest.length >= ROW ? rest.slice(0, rest.length - (rest.length % ROW)) : rest;

  return (
    <div className="shell pt-4 pb-20 lg:pt-6 lg:pb-28">
      <section aria-labelledby="shop-name" className="grid gap-x-5 gap-y-6 lg:grid-cols-[minmax(0,7fr)_minmax(0,5fr)]">
        <div className="flex flex-col lg:order-last">
          <div className="pt-4 pb-2 lg:pt-2 lg:pb-10 lg:pl-8">
            <h1 id="shop-name" className="text-3xl [overflow-wrap:anywhere]">{shop.name}</h1>
            {tagline && <p className="mt-4 max-w-md text-lg">{tagline}</p>}
            <Link href="/search" className={buttonClass("primary", "mt-6")}>{latest.totalItems > 1 ? `See all ${plural(latest.totalItems, "product")}` : "See the product"}</Link>
          </div>
          {second && <Feature product={second} sizes="(min-width: 1024px) 40vw, 1px" className="mt-auto max-lg:hidden" frame="aspect-[5/4]" />}
        </div>
        <Feature product={lead} priority sizes="(min-width: 1344px) 760px, (min-width: 1024px) 57vw, 94vw" frame="aspect-4/5 sm:max-lg:aspect-[4/3] lg:aspect-auto lg:h-[min(46rem,calc(100dvh-10rem))] lg:min-h-[34rem]" />
      </section>

      {shelves.length > 1 && (
        <section aria-labelledby="departments" className="mt-16 lg:mt-24">
          <h2 id="departments" className="mb-6 text-2xl">Shop by category</h2>
          <ul role="list" className={cx("grid grid-cols-2 gap-x-3 gap-y-7 sm:gap-x-5", shelves.length % 3 === 0 && "md:grid-cols-3", shelves.length === 4 && "lg:grid-cols-4")}>
            {shelves.map((c) => (
              <li key={c.id} className={cx("min-w-0", shelves.length % 2 === 1 && "max-md:last:col-span-2")}>
                <Link href={`/c/${c.id}`} className="group block">
                  <Plate src={c.photo} alt="" sizes="(min-width: 1344px) 420px, (min-width: 768px) 32vw, 94vw" className="h-56 sm:h-80 lg:h-96" />
                  <span className="mt-3 flex flex-wrap items-baseline justify-between gap-x-4"><span className="text-lg font-medium underline-offset-4 group-hover:underline">{c.name}</span><span className="num text-sm text-muted">{plural(c.totalItems, "product")}</span></span>
                </Link>
              </li>
            ))}
          </ul>
        </section>
      )}

      {arrivals.length > 0 && (
        <section aria-labelledby="new" className="mt-16 lg:mt-24">
          <div className="mb-6 flex flex-wrap items-baseline justify-between gap-x-6 gap-y-2">
            <h2 id="new" className="text-2xl">New in the shop</h2>
            <Link href="/search" className="quiet-link inline-flex min-h-6 items-center">See all products</Link>
          </div>
          <ProductGrid products={arrivals} />
        </section>
      )}
    </div>
  );
}

/** The last photo of a product, usually another colour, so a small shop does not show one picture twice on this page. */
async function otherPhoto(shop: string, p: ProductCard): Promise<string | null> {
  const content = await catalogApi.product(shop, p.slug).then((page) => page.content, () => null);
  return [...(content?.images ?? []), ...Object.values(content?.imagesByOptionValue ?? {}).flat()].at(-1) ?? p.imageUrl;
}

function Feature({ product: p, frame, sizes, priority = false, className }: { product: ProductCard; frame: string; sizes: string; priority?: boolean; className?: string }) {
  return (
    <Link href={`/p/${p.slug}`} className={cx("group block min-w-0", className)}>
      <Plate src={p.imageUrl} alt="" priority={priority} sizes={sizes} className={frame} />
      <span className="mt-3 flex flex-wrap items-baseline justify-between gap-x-4">
        <span className="underline-offset-4 group-hover:underline">{p.name}</span><span className="num">{priceRange(p.minPrice, p.maxPrice)}</span>
      </span>
    </Link>
  );
}
