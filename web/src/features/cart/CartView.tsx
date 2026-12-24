"use client";
import { cx } from "@/shared/lib/cx";
import { Minus, Plus, Trash2 } from "lucide-react";
import Link from "next/link";
import { isBuyer, useUser } from "@/features/auth";
import { errorText } from "@/shared/api/errors";
import type { CartLine } from "@/shared/api/types";
import { listed, money, plural } from "@/shared/lib/format";
import { Button, buttonClass, Empty, Notice, Plate, Price, ServerLink, Skeletons } from "@/shared/ui";
import { MAX_QUANTITY, useCart, useSetQuantity } from "./useCart";

export const lineBlocked = (l: CartLine) => !l.sellable || l.stock === "OUT_OF_STOCK";

export function CartView() {
  const user = useUser();
  const cart = useCart();
  const setQuantity = useSetQuantity();

  if (user === null) {
    return (
      <Empty title="Sign in to see your cart" action={<><ServerLink href="/login?next=/cart" className={buttonClass()}>Sign in</ServerLink><ServerLink href="/register?next=/cart" className={buttonClass("secondary")}>Create an account</ServerLink></>}>
        Your cart is kept with your account, so it is the same on every device.
      </Empty>
    );
  }
  if (user && !user.tenant) return <Empty title="Join this shop to start a cart" action={<Link href="/join?next=/cart" className={buttonClass()}>Continue</Link>} />;
  if (user && !isBuyer(user)) return <Empty title="This account cannot buy">Sign in with a customer account to use the cart.</Empty>;
  if (cart.isError) return <Notice tone="danger">{errorText(cart.error)} <button type="button" className="quiet-link" onClick={() => void cart.refetch()}>Load the cart again</button></Notice>;
  if (!cart.data) return <Skeletons rows={3} className="h-32" />;
  const { lines, subtotal, itemCount } = cart.data;
  if (lines.length === 0) return <Empty title="Your cart is empty" action={<Link href="/" className={buttonClass()}>Browse products</Link>} />;
  const blocked = lines.some(lineBlocked);

  return (
    <div className="grid gap-x-14 gap-y-10 lg:grid-cols-[minmax(0,1fr)_23rem]">
      <ul role="list" className="divide-y divide-line border-y border-line">
        {lines.map((l, i) => <Line key={l.variantId} line={l} first={i === 0} onQuantity={(q) => setQuantity(l.variantId, q)} />)}
      </ul>
      <section aria-labelledby="summary" className="self-start rounded-lg bg-canvas p-5 sm:p-7 lg:sticky lg:top-24">
        <h2 id="summary" className="text-xl">Summary</h2>
        <dl className="num mt-4 flex justify-between">
          <dt>{plural(itemCount, "item")}</dt>
          <dd className="font-semibold" aria-live="polite">{money(subtotal)}</dd>
        </dl>
        {blocked && <Notice tone="warn" className="mt-4">Remove the items that are no longer available to continue.</Notice>}
        {blocked
          ? <Button disabled className="mt-5 w-full">Check out</Button>
          : <Link href="/checkout" className={buttonClass("primary", "mt-5 min-h-13 w-full")}>Check out</Link>}
        <p className="mt-3 text-sm text-muted">Prices and stock are confirmed when you place the order.</p>
      </section>
    </div>
  );
}

function Line({ line: l, first, onQuantity }: { line: CartLine; first: boolean; onQuantity: (quantity: number) => void }) {
  const href = `/p/${l.productSlug}?variant=${l.variantId}`;
  const step = "grid size-11 place-items-center hover:bg-plate disabled:opacity-40";
  return (
    <li className="grid grid-cols-[5.5rem_minmax(0,1fr)] gap-x-4 py-6 sm:grid-cols-[8rem_minmax(0,1fr)_auto] sm:gap-x-6">
      <Link href={href} aria-hidden tabIndex={-1}><Plate src={l.imageUrl} alt="" priority={first} sizes="128px" className="aspect-4/5" /></Link>
      <div className="min-w-0">
        <h2 className="text-base leading-snug font-medium"><Link href={href} className="hover:underline">{l.productName}</Link></h2>
        {l.label && <p className="text-sm text-muted">{l.label}</p>}
        <Price price={l.unitPrice} mrp={l.mrp} />
        {lineBlocked(l) && <p className="text-sm font-medium text-danger">{l.sellable ? "Sold out" : "No longer sold"}</p>}
        {!lineBlocked(l) && l.stock === "LOW_STOCK" && <p className="text-sm font-medium text-warn">Only a few left</p>}
        <div className="mt-3 flex flex-wrap items-center gap-3">
          {!lineBlocked(l) && (
            <div role="group" aria-label={`Quantity of ${l.productName}`} className="flex rounded-sm border border-field">
              <button type="button" className={step} aria-label="One less" disabled={l.quantity <= 1} onClick={() => onQuantity(l.quantity - 1)}><Minus aria-hidden className="size-4" /></button>
              <output className="num grid w-9 place-items-center font-semibold">{l.quantity}</output>
              <button type="button" className={step} aria-label="One more" disabled={l.quantity >= MAX_QUANTITY} onClick={() => onQuantity(l.quantity + 1)}><Plus aria-hidden className="size-4" /></button>
            </div>
          )}
          <Button tone="quiet" className="px-3" aria-label={`Remove ${listed(l.productName, l.label)}`} onClick={() => onQuantity(0)}><Trash2 aria-hidden className="size-4" /><span className="max-sm:hidden">Remove</span></Button>
        </div>
      </div>
      <p className={cx("num col-start-2 mt-2 font-semibold sm:col-start-3 sm:mt-0", l.quantity === 1 && "max-sm:hidden")}><span className="sr-only">Line total </span>{money(l.lineTotal)}</p>
    </li>
  );
}
