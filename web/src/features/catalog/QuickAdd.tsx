"use client";
import { useQuery } from "@tanstack/react-query";
import { Plus } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { useAddToCart } from "@/features/cart";
import { errorText } from "@/shared/api/errors";
import { http } from "@/shared/api/http";
import type { ProductPage } from "@/shared/api/types";
import { Button, buttonClass, Dialog, Notice, Plate, Price, Skeletons, StockTag } from "@/shared/ui";
import { Options } from "./Choice";
import { choose, findVariant, imagesFor, selectionFor, type Selection } from "./variantMatrix";

/** Lets a buyer choose and add without leaving the list. The product is asked for only when the sheet opens. */
export function QuickAdd({ slug, name }: { slug: string; name: string }) {
  const [open, setOpen] = useState(false);
  const product = useQuery({
    queryKey: ["product", slug], queryFn: () => http<ProductPage>(`/api/products/${slug}`), enabled: open, staleTime: 15_000, meta: { quiet: true },
  });
  return (
    <>
      <button type="button" aria-label={`Quick add ${name}`} onClick={() => setOpen(true)}
        className="absolute right-2.5 bottom-2.5 z-10 grid size-11 place-items-center rounded-sm bg-white text-ink transition duration-150 group-focus-within:opacity-100 group-hover:opacity-100 hover:bg-ink hover:text-white active:translate-y-px [@media(hover:hover)]:opacity-0">
        <Plus aria-hidden className="size-5" />
      </button>
      <Dialog open={open} onOpenChange={setOpen} title={name}>
        {product.data ? <Choose page={product.data} onDone={() => setOpen(false)} />
          : product.isError ? <Notice tone="danger">{errorText(product.error)}</Notice>
          : <Skeletons rows={3} className="h-14" />}
      </Dialog>
    </>
  );
}

function Choose({ page, onDone }: { page: ProductPage; onDone: () => void }) {
  const [sel, setSel] = useState<Selection>(() => selectionFor(page, page.defaultVariantId));
  const add = useAddToCart();
  const variant = findVariant(page, sel);
  const soldOut = variant?.stock === "OUT_OF_STOCK";
  return (
    <>
      <div className="grid grid-cols-[7rem_minmax(0,1fr)] gap-5">
        <Plate src={imagesFor(page, sel)[0]} alt="" sizes="112px" className="aspect-4/5" />
        <div className="space-y-2 self-center" aria-live="polite">
          {variant ? <><Price price={variant.price} mrp={variant.mrp} size="lg" /><StockTag status={variant.stock} /></> : <p className="text-muted">This combination is not made. Choose another.</p>}
        </div>
      </div>
      <Options page={page} sel={sel} stock={{}} idPrefix="quick" onPick={(o, v) => setSel(choose(page, sel, o, v, {}))} />
      <div className="mt-7 flex flex-wrap gap-3">
        <Button className="flex-1" disabled={!variant || soldOut} busy={add.isPending}
          onClick={() => variant && add.mutate({ variantId: variant.id, quantity: 1 }, { onSuccess: onDone })}>{soldOut ? "Sold out" : "Add to cart"}</Button>
        <Link href={`/p/${page.slug}`} className={buttonClass("secondary")}>Full details</Link>
      </div>
    </>
  );
}
