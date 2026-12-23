"use client";
import Link from "next/link";
import { errorText } from "@/shared/api/errors";
import { Button, buttonClass, Empty, Notice, Plate, Price, Skeletons, StockTag, Tag } from "@/shared/ui";
import { useWishlist } from "./useWishlist";

export function WishlistView() {
  const { list, move, remove } = useWishlist();
  if (list.isError) return <Notice tone="danger">{errorText(list.error)}</Notice>;
  if (!list.data) return <Skeletons rows={3} className="h-28" />;
  if (list.data.length === 0) {
    return <Empty title="Nothing saved yet" action={<Link href="/" className={buttonClass()}>Browse products</Link>}>Use the heart on a product page to keep it here.</Empty>;
  }
  return (
    <ul role="list" className="divide-y divide-line border-y border-line">
      {list.data.map((i) => {
        const href = `/p/${i.productSlug}?variant=${i.variantId}`;
        const plate = <Plate src={i.imageUrl} alt="" sizes="112px" className="aspect-4/5" />;
        return (
          <li key={i.variantId} className="grid grid-cols-[5.5rem_minmax(0,1fr)] items-center gap-x-4 gap-y-3 py-5 md:grid-cols-[7rem_minmax(0,1fr)_auto] md:gap-x-6">
            {i.sellable ? <Link href={href} aria-hidden tabIndex={-1}>{plate}</Link> : plate}
            <div className="min-w-0 space-y-1">
              <h2 className="text-base leading-snug font-semibold [font-stretch:100%]">{i.sellable ? <Link href={href} className="hover:underline">{i.productName}</Link> : i.productName}</h2>
              <p className="text-sm text-muted">{i.label}</p>
              <Price price={i.price} mrp={i.mrp} />
              {i.sellable ? <StockTag status={i.stock} /> : <Tag>No longer sold</Tag>}
            </div>
            <div className="col-span-2 flex flex-wrap gap-3 md:col-span-1">
              <Button busy={move.isPending && move.variables === i.variantId} disabled={!i.sellable || i.stock === "OUT_OF_STOCK"} onClick={() => move.mutate(i.variantId)}>Move to cart</Button>
              <Button tone="secondary" aria-label={`Remove ${i.productName} from wishlist`} busy={remove.isPending && remove.variables === i.variantId} onClick={() => remove.mutate(i.variantId)}>Remove</Button>
            </div>
          </li>
        );
      })}
    </ul>
  );
}
