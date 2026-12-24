"use client";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Heart, LoaderCircle, Maximize2 } from "lucide-react";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useAddToCart } from "@/features/cart";
import { useProductStream, type LiveMessage } from "@/features/live";
import { useWishlist } from "@/features/wishlist";
import { http } from "@/shared/api/http";
import type { ProductPage, StockMap, StockStatus } from "@/shared/api/types";
import { cx } from "@/shared/lib/cx";
import { Button, Dialog, Plate, Price, StockTag } from "@/shared/ui";
import { Options } from "./Choice";
import { choose, findVariant, imagesFor, selectionFor, stockOf } from "./variantMatrix";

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

export function ProductView({ page, shopId, crumbs, about, children }: { page: ProductPage; shopId: string; crumbs: React.ReactNode; about?: React.ReactNode; children: React.ReactNode }) {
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

  const buy = () => { if (variant) add.mutate({ variantId: variant.id, quantity: 1 }); };
  const images = imagesFor(page, sel);
  const buyRow = useRef<HTMLDivElement>(null);
  const passed = usePassed(buyRow);

  return (
    <>
      <div className="shell pt-5 pb-14 lg:pt-6 lg:pb-20">
        {crumbs}
        <div className="mt-4 grid gap-x-12 gap-y-7 lg:mt-6 lg:grid-cols-[minmax(0,1.45fr)_minmax(20rem,1fr)] xl:gap-x-20">
          <Gallery key={images.join()} images={images} name={page.name} />
          <div className="max-w-xl">
            <h1 className="text-2xl [overflow-wrap:anywhere]">{page.name}</h1>
            <div className="mt-3 flex min-h-8 flex-wrap items-center gap-x-4 gap-y-1" aria-live="polite">
              {variant
                ? <><Price price={variant.price} mrp={variant.mrp} size="lg" /><StockTag status={status} /></>
                : <p className="text-muted">This combination is not made. Choose another.</p>}
            </div>
            <Options page={page} sel={sel} stock={stock} onPick={pick} />
            <div ref={buyRow} className="mt-8 flex gap-3">
              <Button className="min-h-13 flex-1" disabled={!variant || soldOut} busy={add.isPending} onClick={buy}>{soldOut ? "Sold out" : "Add to cart"}</Button>
              <Button tone="secondary" className="min-h-13 w-13 px-0" disabled={!variant} aria-pressed={saved}
                aria-label={saved ? "Remove from wishlist" : "Save to wishlist"} busy={false}
                onClick={() => variant && !wishlist.pending && wishlist.toggle(variant.id)}>
                {wishlist.pending
                  ? <LoaderCircle aria-hidden className="size-5 animate-spin" />
                  : <Heart aria-hidden className={cx("size-5", saved && "fill-danger text-danger")} />}
              </Button>
            </div>
            {about}
            {variant && <p className="mt-6 text-sm text-muted [overflow-wrap:anywhere]">Item code {variant.sku}</p>}
          </div>
        </div>
      </div>
      {children}
      {variant && !soldOut && passed && (
        <div className="anim-rise fixed inset-x-0 bottom-0 z-20 border-t border-line bg-white lg:hidden">
          <div className="shell flex items-center justify-between gap-4 py-2.5">
            <div className="min-w-0"><p className="truncate text-sm font-semibold">{page.name}</p><Price price={variant.price} /></div>
            <Button busy={add.isPending} onClick={buy} aria-label={`Add to cart: ${page.name}`}>Add to cart</Button>
          </div>
        </div>
      )}
    </>
  );
}

/** True once the element has scrolled out above the window. */
function usePassed(ref: React.RefObject<HTMLElement | null>): boolean {
  const [passed, setPassed] = useState(false);
  useEffect(() => {
    if (!ref.current || typeof IntersectionObserver === "undefined") return;
    const seen = new IntersectionObserver(([e]) => setPassed(!!e && !e.isIntersecting && e.boundingClientRect.bottom < 0));
    seen.observe(ref.current);
    return () => seen.disconnect();
  }, [ref]);
  return passed;
}

function Gallery({ images, name }: { images: string[]; name: string }) {
  const [active, setActive] = useState(0);
  const [large, setLarge] = useState(false);
  const src = images[active];
  const alt = images.length > 1 ? `${name}, photo ${active + 1} of ${images.length}` : name;
  return (
    <div className={cx("grid min-w-0 gap-3 lg:sticky lg:top-24 lg:self-start", images.length > 1 && "lg:grid-cols-[4.5rem_minmax(0,1fr)]")}>
      <div className="relative min-w-0 lg:order-last">
        <Plate src={src} alt={alt} priority sizes="(min-width: 1344px) 700px, (min-width: 1024px) 55vw, 94vw" className="aspect-square" />
        {src && <button type="button" aria-label="See the whole photo" onClick={() => setLarge(true)} className="absolute right-3 bottom-3 grid size-11 place-items-center rounded-sm bg-white hover:bg-ink hover:text-white"><Maximize2 aria-hidden className="size-4.5" /></button>}
      </div>
      {images.length > 1 && (
        <ul role="list" className="flex flex-wrap gap-3 lg:flex-col lg:flex-nowrap">
          {images.map((s, i) => (
            <li key={s}>
              <button type="button" aria-label={`Show photo ${i + 1}`} aria-pressed={i === active} onClick={() => setActive(i)}
                className={cx("block rounded-sm outline-offset-2", i === active ? "ring-2 ring-ink ring-offset-2" : "opacity-75 hover:opacity-100")}>
                <Plate src={s} alt="" sizes="72px" className="size-16 lg:size-18" />
              </button>
            </li>
          ))}
        </ul>
      )}
      <Dialog open={large} onOpenChange={setLarge} title={name}>
        <Plate src={src} alt={alt} whole sizes="(min-width: 640px) 600px, 94vw" className="h-[65dvh] !bg-white" />
      </Dialog>
    </div>
  );
}
