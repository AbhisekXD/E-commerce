"use client";
import { useMutation } from "@tanstack/react-query";
import { ImagePlus, Trash2 } from "lucide-react";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { ApiError } from "@/shared/api/errors";
import { http } from "@/shared/api/http";
import type { AdminProduct, AdminVariant, Category, ImageRef } from "@/shared/api/types";
import { number } from "@/shared/lib/format";
import { Button, buttonClass, ConfirmDialog, Plate, SelectField, TextArea, TextField, toast } from "@/shared/ui";
import { AddVariants } from "./AddVariants";
import { AttributeRows } from "./AttributeRows";
import { mrpField, priceField, toAttributes } from "./productForm";
import { fileProblem, IMAGE_TYPES, uploadImage } from "./upload";

export function ProductEditor({ product, categories }: { product: AdminProduct; categories: Category[] }) {
  return (
    <div className="max-w-5xl space-y-5">
      {/* The version is the key: after a save the form starts again from what the API stored. */}
      <Details key={product.version} product={product} categories={categories} />
      <Photos product={product} />
      <Variants product={product} />
      <Remove product={product} />
    </div>
  );
}

/** The fields of the form as the API stores them. */
const stored = (p: AdminProduct) => JSON.stringify([p.name, p.categoryId, p.active, p.description ?? "", Object.entries(p.attributes ?? {}).sort()]);

function Details({ product: p, categories }: { product: AdminProduct; categories: Category[] }) {
  const router = useRouter();
  const [form, setForm] = useState({
    name: p.name, categoryId: String(p.categoryId ?? ""), active: p.active, description: p.description ?? "",
    attributes: Object.entries(p.attributes ?? {}).map(([key, value]) => ({ key, value })),
  });
  const [nameError, setNameError] = useState<string>();
  const save = useMutation({
    mutationFn: async () => {
      const path = `/api/admin/products/${p.id}` as const;
      const send = (version: number) => http(path, {
        method: "PATCH",
        body: { ...form, name: form.name.trim(), categoryId: Number(form.categoryId) || null, attributes: toAttributes(form.attributes), version },
      });
      try {
        return await send(p.version);
      } catch (e) {
        if (!(e instanceof ApiError) || e.code !== "CONCURRENT_MODIFICATION") throw e;
        // Photos are resized in the background, which also raises the version. That is no reason to refuse the seller's text.
        const now = await http<AdminProduct>(path);
        if (stored(now) !== stored(p)) throw e;
        return send(now.version);
      }
    },
    onSuccess: () => { toast.ok("Changes saved"); router.refresh(); },
  });
  return (
    <form noValidate className="panel space-y-5 p-5 sm:p-7" onSubmit={(e) => {
      e.preventDefault();
      const missing = form.name.trim().length < 2;
      setNameError(missing ? "Enter a name" : undefined);
      if (!missing && !save.isPending) save.mutate();
    }}>
      <h2 className="text-xl">Details</h2>
      <TextField id="name" label="Name" value={form.name} error={nameError} maxLength={200} onChange={(e) => setForm({ ...form, name: e.target.value })} />
      <SelectField id="category" label="Category" value={form.categoryId} onChange={(e) => setForm({ ...form, categoryId: e.target.value })}>
        <option value="" disabled>Choose a category</option>
        {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
      </SelectField>
      <TextArea id="description" label="Description" optional maxLength={10_000} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} />
      <AttributeRows rows={form.attributes} onChange={(attributes) => setForm({ ...form, attributes })} />
      <label className="flex min-h-11 items-center gap-3 font-medium"><input type="checkbox" className="size-5" checked={form.active} onChange={(e) => setForm({ ...form, active: e.target.checked })} />Show in the shop</label>
      <Button type="submit" busy={save.isPending}>Save changes</Button>
    </form>
  );
}

function Photos({ product: p }: { product: AdminProduct }) {
  const router = useRouter();
  const upload = useMutation({
    mutationFn: ({ file, valueId }: { file: File; valueId: number | null }) => uploadImage(p.id, file, valueId),
    onSuccess: () => { toast.ok("Photo added"); router.refresh(); },
  });
  const [removing, setRemoving] = useState<{ image: ImageRef; name: string } | null>(null);
  const remove = useMutation({
    mutationFn: (id: number) => http(`/api/admin/media/${id}`, { method: "DELETE" }),
    onSuccess: () => { toast.ok("Photo removed"); router.refresh(); },
    onSettled: () => setRemoving(null),
  });
  const of = (id: number | null) => p.images.filter((i) => i.optionValueId === id);
  const pictured = p.options.flatMap((o) => o.values.filter((v) => v.swatch ?? of(v.id).length > 0));
  const groups = [{ id: null as number | null, label: "All variants" }, ...pictured.map((v) => ({ id: v.id, label: v.value }))];
  return (
    <section aria-labelledby="photos" className="panel p-5 sm:p-7">
      <h2 id="photos" className="text-xl">Photos</h2>
      <p className="mt-1 text-muted">Photos of a colour appear when a buyer picks that colour. JPEG, PNG, WebP or AVIF, up to 10 MB.</p>
      <div className="mt-5 space-y-6">
        {groups.map((g) => {
          const busy = upload.isPending && upload.variables.valueId === g.id;
          return (
            <div key={g.id ?? "all"}>
              <h3 className="mb-2 text-base">{g.label}</h3>
              <div className="flex flex-wrap items-center gap-3">
                {of(g.id).map((image, i) => {
                  const name = `${g.label}, photo ${i + 1}`;
                  return (
                    <div key={image.id} className="w-24">
                      <Plate src={image.url} alt={`${p.name}, ${name}`} sizes="96px" className="size-24" />
                      <Button tone="quiet" className="w-full px-1 text-sm" aria-label={`Remove ${name}`} onClick={() => setRemoving({ image, name })}><Trash2 aria-hidden className="size-4" />Remove</Button>
                    </div>
                  );
                })}
                <label className={buttonClass("secondary", "has-focus-visible:outline-3 has-focus-visible:outline-offset-2 has-focus-visible:outline-ink")} aria-disabled={busy}>
                  <ImagePlus aria-hidden className="size-5" />{busy ? "Uploading" : "Add photo"}<span className="sr-only"> for {g.label}</span>
                  <input type="file" accept={IMAGE_TYPES.join()} className="sr-only" disabled={upload.isPending} onChange={(e) => {
                    const file = e.target.files?.[0];
                    e.target.value = "";
                    if (!file) return;
                    const problem = fileProblem(file);
                    if (problem) toast.error(problem); else upload.mutate({ file, valueId: g.id });
                  }} />
                </label>
              </div>
            </div>
          );
        })}
      </div>
      <ConfirmDialog open={!!removing} onOpenChange={() => setRemoving(null)} title="Remove this photo?" description={`${removing?.name ?? ""} disappears from the shop. This cannot be undone.`}
        confirm="Remove photo" cancel="Keep photo" busy={remove.isPending} onConfirm={() => { if (removing) remove.mutate(removing.image.id); }} />
    </section>
  );
}

function Variants({ product: p }: { product: AdminProduct }) {
  const names = new Map(p.options.flatMap((o) => o.values.map((v) => [v.id, v.value] as const)));
  return (
    <section aria-labelledby="variants" className="panel p-5 sm:p-7">
      <h2 id="variants" className="text-xl">Prices</h2>
      <ul role="list" className="mt-4 divide-y divide-line border-t border-line">
        {p.variants.map((v) => <VariantRow key={`${v.id}-${v.version}`} variant={v} label={v.optionValueIds.map((id) => names.get(id)).join(" / ") || "Single item"} />)}
      </ul>
      <AddVariants key={p.variants.length} product={p} />
    </section>
  );
}

function Remove({ product: p }: { product: AdminProduct }) {
  const router = useRouter();
  const [asking, setAsking] = useState(false);
  const remove = useMutation({
    mutationFn: () => http(`/api/admin/products/${p.id}`, { method: "DELETE" }),
    onSuccess: () => { toast.ok(`${p.name} deleted`); router.push("/seller/products"); router.refresh(); },
    onSettled: () => setAsking(false),
  });
  return (
    <section aria-labelledby="delete" className="panel p-5 sm:p-7">
      <h2 id="delete" className="text-xl">Delete product</h2>
      <p className="mt-1 mb-5 text-muted">Orders that contain it stay as they are. To take it off sale for a while, untick "Show in the shop" instead.</p>
      <Button tone="danger" onClick={() => setAsking(true)}><Trash2 aria-hidden className="size-5" />Delete product</Button>
      <ConfirmDialog open={asking} onOpenChange={setAsking} title={`Delete ${p.name}?`} description="It disappears from the shop, with its photos, prices and stock. This cannot be undone."
        confirm="Delete product" cancel="Keep product" busy={remove.isPending} onConfirm={() => remove.mutate()} />
    </section>
  );
}

function VariantRow({ variant: v, label }: { variant: AdminVariant; label: string }) {
  const router = useRouter();
  const [form, setForm] = useState({ price: String(v.price), mrp: v.mrp === null ? "" : String(v.mrp), active: v.active });
  const [errors, setErrors] = useState<{ price?: string | undefined; mrp?: string | undefined }>({});
  const save = useMutation({
    mutationFn: (body: { price: number; mrp: number | null }) => http(`/api/admin/variants/${v.id}`, { method: "PATCH", body: { ...body, active: form.active, version: v.version } }),
    onSuccess: () => { toast.ok(`${label} saved`); router.refresh(); },
  });
  const submit = () => {
    const price = priceField.safeParse(form.price);
    const mrp = mrpField.safeParse(form.mrp);
    const low = price.success && mrp.success && mrp.data !== null && mrp.data < price.data;
    setErrors({ price: price.error?.issues[0]?.message, mrp: low ? "MRP cannot be lower than the price" : mrp.error?.issues[0]?.message });
    // The API reads a missing MRP as "no change". An MRP equal to the price is how it is taken away: the shop then shows no discount.
    if (price.success && mrp.success && !low) save.mutate({ price: price.data, mrp: mrp.data ?? (v.mrp === null ? null : price.data) });
  };
  return (
    <li className="py-4">
      <form noValidate onSubmit={(e) => { e.preventDefault(); if (!save.isPending) submit(); }} className="grid grid-cols-2 items-start gap-3 md:grid-cols-[minmax(10rem,1fr)_7rem_7rem_7.5rem_auto] md:gap-4">
        <div className="col-span-2 md:col-span-1 md:pt-5"><h3 className="text-base">{label}</h3><p className="text-sm text-muted [overflow-wrap:anywhere]">{v.sku}, {number(v.stock)} in stock</p></div>
        <TextField id={`price-${v.id}`} label="Price" inputMode="decimal" value={form.price} error={errors.price} onChange={(e) => setForm({ ...form, price: e.target.value })} />
        <TextField id={`mrp-${v.id}`} label="MRP" inputMode="decimal" value={form.mrp} error={errors.mrp} onChange={(e) => setForm({ ...form, mrp: e.target.value })} />
        <label className="flex min-h-11 items-center gap-3 md:mt-7"><input type="checkbox" className="size-5" checked={form.active} onChange={(e) => setForm({ ...form, active: e.target.checked })} />On sale</label>
        <Button type="submit" tone="secondary" className="md:mt-7" busy={save.isPending} aria-label={`Save ${label}`}>Save</Button>
      </form>
    </li>
  );
}
