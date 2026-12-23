import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { ProductView } from "@/features/catalog";
import { catalogApi, productJsonLd } from "@/features/catalog/server";
import { ApiError } from "@/shared/api/errors";

type Props = { params: Promise<{ shop: string; slug: string }> };
export const revalidate = 600;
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
  return (
    <>
      {category && <p className="mb-4"><Link href={`/c/${category.id}`} className="quiet-link inline-flex min-h-6 items-center text-muted">{category.name}</Link></p>}
      <ProductView page={page} shopId={shop}>
        {(page.content?.description ?? attributes.length > 0) && (
          <section aria-labelledby="about" className="mt-9 border-t border-line pt-7">
            <h2 id="about" className="text-lg">About this product</h2>
            {page.content?.description && <p className="mt-3 max-w-prose whitespace-pre-line">{page.content.description}</p>}
            {attributes.length > 0 && (
              <dl className="mt-5 grid grid-cols-[auto_minmax(0,1fr)] gap-x-8 gap-y-2">
                {attributes.map(([k, v]) => <div key={k} className="contents"><dt className="text-muted">{k}</dt><dd>{v}</dd></div>)}
              </dl>
            )}
          </section>
        )}
      </ProductView>
      <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: productJsonLd(page) }} />
    </>
  );
}
