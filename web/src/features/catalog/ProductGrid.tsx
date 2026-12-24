import Link from "next/link";
import type { ProductCard } from "@/shared/api/types";
import { cx } from "@/shared/lib/cx";
import { Plate, Price } from "@/shared/ui";
import { QuickAdd } from "./QuickAdd";

export function ProductTile({ product: p, sizes, priority = false, heading: Heading = "h3" }:
  { product: ProductCard; sizes: string; priority?: boolean; heading?: "h2" | "h3" }) {
  const out = p.stock === "OUT_OF_STOCK";
  return (
    <article className="group relative flex h-full min-w-0 flex-col">
      <div className="relative">
        <Plate src={p.imageUrl} alt="" sizes={sizes} priority={priority} className={cx("aspect-4/5", out && "opacity-60")} />
        {out && <p className="absolute top-2.5 left-2.5 rounded-sm bg-white px-2 py-0.5 text-sm">Sold out</p>}
        {p.stock === "LOW_STOCK" && <p className="absolute top-2.5 left-2.5 rounded-sm bg-white px-2 py-0.5 text-sm">Only a few left</p>}
        {!out && <QuickAdd slug={p.slug} name={p.name} />}
      </div>
      <Heading className="mt-3 text-base leading-snug font-normal"><Link href={`/p/${p.slug}`} className="after:absolute after:inset-0 group-hover:underline group-hover:underline-offset-4">{p.name}</Link></Heading>
      <Price price={p.minPrice} mrp={p.mrp} from={p.maxPrice > p.minPrice} />
    </article>
  );
}

export function ProductGrid({ products, eager = 0, heading = "h3", columns = 4 }: { products: ProductCard[]; eager?: number; heading?: "h2" | "h3"; columns?: 3 | 4 }) {
  return (
    <ul role="list" className={cx("grid grid-cols-2 gap-x-3 gap-y-8 sm:gap-x-5 md:grid-cols-3 lg:gap-y-12", columns === 4 && "lg:grid-cols-4")}>
      {products.map((p, i) => (
        <li key={p.id} className="min-w-0">
          <ProductTile product={p} heading={heading} priority={i < eager} sizes="(min-width: 1344px) 330px, (min-width: 1024px) 26vw, (min-width: 768px) 32vw, 48vw" />
        </li>
      ))}
    </ul>
  );
}
