"use client";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Check, Heart, LoaderCircle } from "lucide-react";
import { useCallback, useEffect, useMemo, useState } from "react";
import { useAddToCart } from "@/features/cart";
import { useProductStream, type LiveMessage } from "@/features/live";
import { useWishlist } from "@/features/wishlist";
import { http } from "@/shared/api/http";
import type { ProductOption, ProductPage, StockMap, StockStatus } from "@/shared/api/types";
import { cx } from "@/shared/lib/cx";
import { luminance, safeSwatch } from "@/shared/lib/theme";
import { Button, Plate, Price, StockTag } from "@/shared/ui";
import { choose, findVariant, imagesFor, isValueAvailable, selectionFor, stockOf, swatchFor } from "./variantMatrix";

const POLL_MS = 30_000;

function useLiveStock(shopId: string, productId: number): StockMap {
  const qc = useQueryClient();
  const key = useMemo(() => ["stock", productId] as const, [productId]);
  const onMessage = useCallback((m: LiveMessage) => {
    if (m.type !== "stock") return;
    qc.setQueryData<StockMap>(key, (old) => ({ ...old, [m.id]: m.data.status as StockStatus }));
  }, [qc, key]);
  const live = useProductStream(shopId, productId, onMessage);
  const { data } = useQuery({
    queryKey: key,
    queryFn: () => http<StockMap>(`/api/products/${productId}/stock`),
    refetchInterval: live ? false : POLL_MS,
    meta: { quiet: true }, // the cached page still shows the last known stock
  });
  return data ?? {};
}

export function ProductView({ page, shopId, children }: { page: ProductPage; shopId: string; children: React.ReactNode }) {
  const [sel, setSel] = useState(() => selectionFor(page, page.defaultVariantId));
  const stock = useLiveStock(shopId, page.id);
  const add = useAddToCart();
  const wishlist = useWishlist();
  const variant = findVariant(page, sel);
  const status = variant ? stockOf(variant, stock) : "OUT_OF_STOCK";
  const soldOut = status === "OUT_OF_STOCK";
  const saved = !!variant && wishlist.has(variant.id);

  // The HTML is the same for every variant, so a shared link picks its variant here.
  useEffect(() => {
    const id = Number(new URLSearchParams(location.search).get("variant"));
    if (id && page.variants.some((v) => v.id === id)) setSel(selectionFor(page, id));
  }, [page]);

  const pick = (optionId: number, valueId: number) => {
    const next = choose(page, sel, optionId, valueId, stock);
    setSel(next);
    const v = findVariant(page, next);
    if (v) window.history.replaceState(null, "", `?variant=${v.id}`);
  };

  return (
    <div className="grid gap-x-12 gap-y-8 lg:grid-cols-[minmax(0,1.35fr)_minmax(20rem,1fr)]">
      <Gallery key={imagesFor(page, sel).join()} images={imagesFor(page, sel)} name={page.name} tint={safeSwatch(swatchFor(page, sel))} />
      <div className="lg:sticky lg:top-6 lg:self-start">
        <h1 className="text-2xl">{page.name}</h1>
        <div className="mt-3 flex min-h-16 flex-wrap items-center gap-x-4 gap-y-2" aria-live="polite">
          {variant
            ? <><Price price={variant.price} mrp={variant.mrp} size="lg" /><StockTag status={status} /></>
            : <p className="text-muted">This combination is not made. Choose another.</p>}
        </div>
        {page.options.map((o) => (
          <OptionGroup key={o.id} option={o} selected={sel[o.id]} onPick={(v) => pick(o.id, v)}
            available={(v) => isValueAvailable(page, sel, o.id, v, stock)} />
        ))}
        <div className="mt-7 flex gap-3">
          <Button className="min-h-13 flex-1 text-lg" disabled={!variant || soldOut} busy={add.isPending}
            onClick={() => variant && add.mutate({ variantId: variant.id, quantity: 1 })}>
            {soldOut ? "Sold out" : "Add to cart"}
          </Button>
          <Button tone="secondary" className="min-h-13 w-13 px-0" disabled={!variant} aria-pressed={saved}
            aria-label={saved ? "Remove from wishlist" : "Save to wishlist"} busy={false}
            onClick={() => variant && !wishlist.pending && wishlist.toggle(variant.id)}>
            {wishlist.pending
              ? <LoaderCircle aria-hidden className="size-5 animate-spin" />
              : <Heart aria-hidden className={cx("size-5", saved && "fill-brand text-brand")} />}
          </Button>
        </div>
        {variant && <p className="mt-4 text-sm text-muted">Item code {variant.sku}</p>}
        {children}
      </div>
    </div>
  );
}

function OptionGroup({ option, selected, available, onPick }:
  { option: ProductOption; selected: number | undefined; available: (id: number) => boolean; onPick: (id: number) => void }) {
  const current = option.values.find((v) => v.id === selected);
  return (
    <fieldset className="mt-6">
      <legend className="mb-2.5 text-base"><span className="font-semibold">{option.name}</span>{current && <span className="text-muted">: {current.value}</span>}</legend>
      <div className="flex flex-wrap gap-2.5">
        {option.values.map((v) => {
          const on = v.id === selected;
          const ok = available(v.id);
          const swatch = safeSwatch(v.swatch);
          return (
            // Sold-out values stay selectable, so a buyer can still look at them and save them for later.
            <label key={v.id} className={cx(
              "relative grid min-h-12 min-w-12 place-items-center rounded-sm border-2 text-base font-medium has-focus-visible:outline-3 has-focus-visible:outline-offset-2 has-focus-visible:outline-ink",
              swatch ? "p-1" : "px-4",
              on ? "border-ink" : "border-line hover:border-field", !swatch && !ok && "text-muted line-through")}>
              <input type="radio" name={`option-${option.id}`} value={v.id} checked={on} onChange={() => onPick(v.id)} className="sr-only" />
              {swatch
                ? <span className="grid size-9 place-items-center rounded-[2px] border border-ink/20" style={{ background: swatch }}>
                    {on && <Check aria-hidden className={cx("size-5", luminance(swatch) > 0.4 ? "text-ink" : "text-white")} />}
                    {!ok && <span aria-hidden className="absolute inset-1 bg-[linear-gradient(to_top_right,transparent_calc(50%-1.5px),#fff_calc(50%-1.5px),#14262a_50%,#fff_calc(50%+1.5px),transparent_calc(50%+1.5px))]" />}
                    <span className="sr-only">{v.value}</span>
                  </span>
                : v.value}
              {!ok && <span className="sr-only">, sold out</span>}
            </label>
          );
        })}
      </div>
    </fieldset>
  );
}

function Gallery({ images, name, tint }: { images: string[]; name: string; tint: string | null }) {
  const [active, setActive] = useState(0);
  return (
    <div className="min-w-0">
      <Plate src={images[active]} alt={images.length > 1 ? `${name}, photo ${active + 1} of ${images.length}` : name} priority tint={tint}
        sizes="(min-width: 1344px) 720px, (min-width: 1024px) 55vw, 94vw" className="aspect-square lg:aspect-[1/1.02]" />
      {images.length > 1 && (
        <ul role="list" className="mt-3 flex flex-wrap gap-3">
          {images.map((src, i) => (
            <li key={src}>
              <button type="button" aria-label={`Show photo ${i + 1}`} aria-pressed={i === active} onClick={() => setActive(i)}
                className={cx("block rounded-sm border-2 p-0.5", i === active ? "border-ink" : "border-transparent hover:border-field")}>
                <Plate src={src} alt="" sizes="72px" tint={tint} className="size-16" />
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
