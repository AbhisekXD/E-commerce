import Link from "next/link";
import type { ProductCard } from "@/shared/api/types";
import { cx } from "@/shared/lib/cx";
import { Plate, Price } from "@/shared/ui";

export function ProductTile({ product: p, sizes, priority = false, plateClass = "aspect-4/5", heading: Heading = "h3" }:
  { product: ProductCard; sizes: string; priority?: boolean; plateClass?: string; heading?: "h2" | "h3" }) {
  const out = p.stock === "OUT_OF_STOCK";
  return (
    <Link href={`/p/${p.slug}`} className="group block min-w-0">
      <div className={cx("relative", out && "opacity-60")}>
        <Plate src={p.imageUrl} alt="" sizes={sizes} priority={priority} className={plateClass} />
      </div>
      <Heading className="mt-3 text-base leading-snug font-medium [font-stretch:100%] tracking-normal group-hover:underline group-hover:underline-offset-4">{p.name}</Heading>
      <Price price={p.minPrice} mrp={p.mrp} from={p.maxPrice > p.minPrice} />
      {out && <p className="text-sm font-medium text-danger">Sold out</p>}
      {p.stock === "LOW_STOCK" && <p className="text-sm font-medium text-warn">Only a few left</p>}
    </Link>
  );
}

export function ProductGrid({ products, eager = 0, heading = "h3" }: { products: ProductCard[]; eager?: number; heading?: "h2" | "h3" }) {
  return (
    <ul role="list" className="grid grid-cols-2 gap-x-4 gap-y-9 md:grid-cols-3 lg:grid-cols-4 lg:gap-x-6 lg:gap-y-12">
      {products.map((p, i) => (
        <li key={p.id} className="min-w-0">
          <ProductTile product={p} heading={heading} priority={i < eager} sizes="(min-width: 1344px) 312px, (min-width: 1024px) 24vw, (min-width: 768px) 32vw, 48vw" />
        </li>
      ))}
    </ul>
  );
}
