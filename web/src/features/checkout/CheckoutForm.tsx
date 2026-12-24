"use client";
import { zodResolver } from "@hookform/resolvers/zod";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { useForm, type FieldPath } from "react-hook-form";
import { lineBlocked, useCart } from "@/features/cart";
import { MethodPicker, pay, useMethodChoice } from "@/features/payments";
import { ApiError, errorText } from "@/shared/api/errors";
import { listed, money } from "@/shared/lib/format";
import { Button, buttonClass, Empty, Notice, Plate, SelectField, Skeletons, TextField, toast } from "@/shared/ui";
import { addressSchema, states, type AddressInput, type AddressOutput } from "./schema";
import { usePlaceOrder } from "./usePlaceOrder";

const names = new Set<string>(Object.keys(addressSchema.shape));

export function CheckoutForm({ shopName, defaultName }: { shopName: string; defaultName: string }) {
  const router = useRouter();
  const cart = useCart();
  const { place, queued } = usePlaceOrder();
  const { method, setMethod } = useMethodChoice();
  const [finishing, setFinishing] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);
  const { register, handleSubmit, setError, formState: { errors } } = useForm<AddressInput, unknown, AddressOutput>({
    resolver: zodResolver(addressSchema), mode: "onTouched",
    defaultValues: { fullName: defaultName, phone: "", line1: "", line2: "", city: "", pincode: "" },
  });

  const submit = handleSubmit(async (address) => {
    if (!method) return;
    setFailure(null);
    setFinishing(true);
    let orderId: number;
    try {
      orderId = (await place.mutateAsync(address)).id;
    } catch (e) {
      setFinishing(false);
      const fields = e instanceof ApiError ? e.fieldErrors : [];
      for (const f of fields) {
        const name = f.field.replace(/^shippingAddress\./, "");
        if (names.has(name)) setError(name as FieldPath<AddressInput>, { message: f.message });
      }
      setFailure(errorText(e));
      if (e instanceof ApiError && e.code === "INSUFFICIENT_STOCK") void cart.refetch();
      return;
    }
    // From here the order exists. Whatever happens to the payment, the order page is where it continues.
    const outcome = await pay(orderId, method, shopName).catch((e: unknown) => { toast.error(errorText(e)); return "failed"; });
    router.replace(`/account/orders/${orderId}?payment=${outcome}`);
  });

  if (cart.isError) return <Notice tone="danger">{errorText(cart.error)}</Notice>;
  if (!cart.data) return <Skeletons rows={4} className="h-16" />;
  const { lines, subtotal } = cart.data;
  if (lines.length === 0 && !finishing) return <Empty title="Your cart is empty" action={<Link href="/" className={buttonClass()}>Browse products</Link>} />;
  if (lines.some(lineBlocked) && !finishing) {
    return <Empty title="Some items are no longer available" action={<Link href="/cart" className={buttonClass()}>Review your cart</Link>}>Remove them from the cart, then check out.</Empty>;
  }
  const field = (name: FieldPath<AddressInput>) => ({ ...register(name), id: name, error: errors[name]?.message });

  return (
    <form onSubmit={(e) => { if (finishing) e.preventDefault(); else void submit(e); }} noValidate className="grid gap-x-14 gap-y-10 lg:grid-cols-[minmax(0,1fr)_25rem]">
      <div className="max-w-2xl space-y-10">
        <section aria-labelledby="address">
          <h2 id="address" className="text-xl">Delivery address</h2>
          <div className="mt-5 grid gap-5 sm:grid-cols-6">
            <TextField label="Full name" autoComplete="name" wrapClass="sm:col-span-3" {...field("fullName")} />
            <TextField label="Mobile number" type="tel" inputMode="tel" autoComplete="tel-national" wrapClass="sm:col-span-3" {...field("phone")} />
            <TextField label="House number and street" autoComplete="address-line1" wrapClass="sm:col-span-6" {...field("line1")} />
            <TextField label="Area or landmark" optional autoComplete="address-line2" wrapClass="sm:col-span-6" {...field("line2")} />
            <TextField label="PIN code" inputMode="numeric" maxLength={6} autoComplete="postal-code" wrapClass="sm:col-span-2" {...field("pincode")} />
            <TextField label="City or town" autoComplete="address-level2" wrapClass="sm:col-span-4" {...field("city")} />
            <SelectField label="State" autoComplete="address-level1" wrapClass="sm:col-span-6" defaultValue="" {...field("state")}>
              <option value="" disabled>Choose a state</option>
              {states.map((s) => <option key={s}>{s}</option>)}
            </SelectField>
          </div>
        </section>
        <section aria-labelledby="payment">
          <h2 id="payment" className="mb-5 text-xl">Payment</h2>
          <MethodPicker value={method} onChange={setMethod} />
        </section>
      </div>
      <section aria-labelledby="your-order" className="self-start rounded-lg bg-canvas p-5 sm:p-7 lg:sticky lg:top-24">
        <h2 id="your-order" className="text-xl">Your order</h2>
        <ul role="list" className="num mt-4 space-y-3">
          {lines.map((l) => (
            <li key={l.variantId} className="grid grid-cols-[3.5rem_minmax(0,1fr)_auto] items-center gap-4">
              <Plate src={l.imageUrl} alt="" sizes="56px" className="aspect-square" />
              <span className="min-w-0">{l.productName}<span className="block text-sm text-muted">{listed(l.label, `quantity ${l.quantity}`)}</span></span>
              <span>{money(l.lineTotal)}</span>
            </li>
          ))}
        </ul>
        <p className="num mt-4 flex justify-between border-t border-line pt-4 text-lg font-semibold"><span>Total</span><span>{money(subtotal)}</span></p>
        {queued && <Notice tone="brand" className="mt-4">Many people are checking out right now. Keep this page open; your order goes through as soon as there is room.</Notice>}
        {failure && <Notice tone="danger" className="mt-4">{failure}</Notice>}
        <Button type="submit" busy={finishing} disabled={!method} className="mt-5 min-h-13 w-full">Place order</Button>
      </section>
    </form>
  );
}
