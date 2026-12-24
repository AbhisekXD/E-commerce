"use client";
import { X } from "lucide-react";
import Link from "next/link";
import { errorText } from "@/shared/api/errors";
import { cx } from "@/shared/lib/cx";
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
    <ul role="list" className="grid grid-cols-2 gap-x-3 gap-y-10 sm:gap-x-5 md:grid-cols-3 lg:grid-cols-4">
      {list.data.map((i) => {
        const href = `/p/${i.productSlug}?variant=${i.variantId}`;
        const plate = <Plate src={i.imageUrl} alt="" sizes="(min-width: 1344px) 330px, (min-width: 768px) 32vw, 48vw" className={cx("aspect-4/5", !i.sellable && "opacity-60")} />;
        return (
          <li key={i.variantId} className="flex min-w-0 flex-col">
            <div className="relative">
              {i.sellable ? <Link href={href} aria-hidden tabIndex={-1} className="group block">{plate}</Link> : plate}
              <Button tone="quiet" className="absolute top-2.5 right-2.5 w-11 bg-white px-0" aria-label={`Remove ${i.productName} from wishlist`} busy={remove.isPending && remove.variables === i.variantId} onClick={() => remove.mutate(i.variantId)}><X aria-hidden className="size-5" /></Button>
            </div>
            <h2 className="mt-3 text-base leading-snug font-normal">{i.sellable ? <Link href={href} className="underline-offset-4 hover:underline">{i.productName}</Link> : i.productName}</h2>
            <p className="text-sm text-muted">{i.label}</p>
            <Price price={i.price} mrp={i.mrp} />
            <div className="mt-1 mb-4">{i.sellable ? <StockTag status={i.stock} /> : <Tag>No longer sold</Tag>}</div>
            <Button tone="secondary" className="mt-auto w-full" busy={move.isPending && move.variables === i.variantId} disabled={!i.sellable || i.stock === "OUT_OF_STOCK"} onClick={() => move.mutate(i.variantId)}>Move to cart</Button>
          </li>
        );
      })}
    </ul>
  );
}
