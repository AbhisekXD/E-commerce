import type { ProductPage } from "@/shared/api/types";

/** "<" is escaped, so product text can never close the script tag it is placed in. */
export function productJsonLd(p: ProductPage): string {
  const prices = p.variants.map((v) => v.price);
  const images = [...(p.content?.images ?? []), ...Object.values(p.content?.imagesByOptionValue ?? {}).flat()];
  return JSON.stringify({
    "@context": "https://schema.org", "@type": "Product", name: p.name, description: p.content?.description ?? undefined, image: images,
    ...(prices.length > 0 && {
      offers: {
        "@type": "AggregateOffer", priceCurrency: "INR", lowPrice: Math.min(...prices), highPrice: Math.max(...prices), offerCount: prices.length,
        availability: `https://schema.org/${p.variants.some((v) => v.stock !== "OUT_OF_STOCK") ? "InStock" : "OutOfStock"}`,
      },
    }),
  }).replace(/</g, "\\u003c");
}
