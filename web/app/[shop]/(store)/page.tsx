import Link from "next/link";
import { ProductGrid } from "@/features/catalog";
import { catalogApi } from "@/features/catalog/server";
import { shopTagline } from "@/shared/lib/theme";
import { buttonClass, Empty, Plate, Price } from "@/shared/ui";

export const revalidate = 60;
/** Allows this page to be cached per shop (see README for what Next.js 15 does with it). Pages that read the session must not say this. */
export const generateStaticParams = () => [];
const SIZE = 13;

export default async function Home({ params }: { params: Promise<{ shop: string }> }) {
  const { shop: id } = await params;
  const [shop, categories, latest] = await Promise.all([
    catalogApi.shop(id), catalogApi.categories(id), catalogApi.products(id, { size: SIZE, sort: "newest" }),
  ]);
  const [lead, ...rest] = latest.items;
  const tagline = shopTagline(shop);
  if (!lead) return <Empty level="h1" title={shop.name}>{tagline && <p className="mb-2">{tagline}</p>}The first products are on their way. Come back soon.</Empty>;

  return (
    <>
      <section aria-labelledby="shop-name" className="grid gap-x-12 gap-y-7 lg:grid-cols-[minmax(0,1.45fr)_minmax(0,1fr)] lg:items-end">
        <Link href={`/p/${lead.slug}`} className="block" tabIndex={-1} aria-hidden>
          <Plate src={lead.imageUrl} alt="" priority sizes="(min-width: 1344px) 750px, (min-width: 1024px) 57vw, 94vw" className="aspect-[1.12] lg:aspect-[1.25]" />
        </Link>
        <div className="flex flex-col gap-8 lg:h-full lg:justify-between">
          <div>
            <h1 id="shop-name" className="text-3xl [overflow-wrap:anywhere]">{shop.name}</h1>
            {tagline && <p className="mt-3 max-w-prose text-lg text-muted">{tagline}</p>}
          </div>
          <div>
            <p className="text-muted">Just arrived</p>
            <h2 className="mt-1 text-xl">{lead.name}</h2>
            <Price price={lead.minPrice} mrp={lead.mrp} from={lead.maxPrice > lead.minPrice} />
            <Link href={`/p/${lead.slug}`} className={buttonClass("primary", "mt-5")}>See this product</Link>
          </div>
        </div>
      </section>

      {categories.length > 0 && (
        <section aria-labelledby="departments" className="mt-16 lg:mt-24">
          <h2 id="departments" className="sr-only">Categories</h2>
          <ul role="list" className="flex flex-wrap gap-x-9 gap-y-2">
            {categories.map((c) => (
              <li key={c.id}><Link href={`/c/${c.id}`} className="inline-flex min-h-11 items-center text-2xl font-[640] text-brand [font-stretch:118%] hover:underline hover:decoration-2 hover:underline-offset-8">{c.name}</Link></li>
            ))}
          </ul>
        </section>
      )}

      {rest.length > 0 && (
        <section aria-labelledby="more" className="mt-14 lg:mt-20">
          <div className="mb-6 flex flex-wrap items-baseline justify-between gap-x-6 gap-y-1">
            <h2 id="more" className="text-2xl">More new products</h2>
            {latest.totalItems > SIZE && <Link href="/search" className="quiet-link font-semibold">See all products</Link>}
          </div>
          <ProductGrid products={rest} />
        </section>
      )}
    </>
  );
}
