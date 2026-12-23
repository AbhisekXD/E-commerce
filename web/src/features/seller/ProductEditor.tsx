"use client";
import { useMutation } from "@tanstack/react-query";
import { ImagePlus } from "lucide-react";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { http } from "@/shared/api/http";
import type { AdminProduct, AdminVariant, Category } from "@/shared/api/types";
import { number } from "@/shared/lib/format";
import { Button, buttonClass, Plate, SelectField, TextArea, TextField, toast } from "@/shared/ui";
import { AttributeRows } from "./AttributeRows";
import { mrpField, priceField, toAttributes } from "./productForm";
import { fileProblem, IMAGE_TYPES, uploadImage } from "./upload";

export function ProductEditor({ product, categories }: { product: AdminProduct; categories: Category[] }) {
  return (
    <div className="space-y-14">
      {/* The version is the key: after a save the form starts again from what the API stored. */}
      <Details key={product.version} product={product} categories={categories} />
      <Photos product={product} />
      <Variants product={product} />
    </div>
  );
}

function Details({ product: p, categories }: { product: AdminProduct; categories: Category[] }) {
  const router = useRouter();
  const [form, setForm] = useState({
    name: p.name, categoryId: String(p.categoryId ?? ""), active: p.active, description: p.content?.description ?? "",
    attributes: Object.entries(p.content?.attributes ?? {}).map(([key, value]) => ({ key, value })),
  });
  const [nameError, setNameError] = useState<string>();
  const save = useMutation({
    mutationFn: () => http(`/api/admin/products/${p.id}`, {
      method: "PATCH",
      body: { ...form, name: form.name.trim(), categoryId: Number(form.categoryId) || null, attributes: toAttributes(form.attributes), version: p.version },
    }),
    onSuccess: () => { toast.ok("Changes saved"); router.refresh(); },
  });
  return (
    <form noValidate className="max-w-3xl space-y-5" onSubmit={(e) => {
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
      <TextArea id="description" label="Description" optional value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} />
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
  const colours = p.options.flatMap((o) => o.values.filter((v) => v.swatch));
  const groups = [{ id: null as number | null, label: "All variants", urls: p.content?.images ?? [] },
    ...colours.map((v) => ({ id: v.id, label: v.value, urls: p.content?.imagesByOptionValue?.[String(v.id)] ?? [] }))];
  return (
    <section aria-labelledby="photos">
      <h2 id="photos" className="text-xl">Photos</h2>
      <p className="mt-1 text-muted">Photos of a colour appear when a buyer picks that colour. JPEG, PNG, WebP or AVIF, up to 10 MB.</p>
      <div className="mt-5 space-y-6">
        {groups.map((g) => {
          const busy = upload.isPending && upload.variables.valueId === g.id;
          return (
            <div key={g.id ?? "all"}>
              <h3 className="mb-2 text-base [font-stretch:100%]">{g.label}</h3>
              <div className="flex flex-wrap items-center gap-3">
                {g.urls.map((u, i) => <Plate key={u} src={u} alt={`${p.name}, ${g.label}, photo ${i + 1}`} sizes="96px" className="size-24" />)}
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
    </section>
  );
}

function Variants({ product: p }: { product: AdminProduct }) {
  const names = new Map(p.options.flatMap((o) => o.values.map((v) => [v.id, v.value] as const)));
  return (
    <section aria-labelledby="variants">
      <h2 id="variants" className="text-xl">Prices</h2>
      <ul role="list" className="mt-4 divide-y divide-line border-y border-line">
        {p.variants.map((v) => <VariantRow key={`${v.id}-${v.version}`} variant={v} label={v.optionValueIds.map((id) => names.get(id)).join(" / ") || "Single item"} />)}
      </ul>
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
    if (price.success && mrp.success && !low) save.mutate({ price: price.data, mrp: mrp.data });
  };
  return (
    <li className="py-4">
      <form noValidate onSubmit={(e) => { e.preventDefault(); if (!save.isPending) submit(); }} className="grid grid-cols-2 items-start gap-3 md:grid-cols-[minmax(10rem,1fr)_7rem_7rem_7.5rem_auto] md:gap-4">
        <div className="col-span-2 md:col-span-1 md:pt-5"><h3 className="text-base [font-stretch:100%]">{label}</h3><p className="text-sm text-muted [overflow-wrap:anywhere]">{v.sku}, {number(v.available)} in stock</p></div>
        <TextField id={`price-${v.id}`} label="Price" inputMode="decimal" value={form.price} error={errors.price} onChange={(e) => setForm({ ...form, price: e.target.value })} />
        <TextField id={`mrp-${v.id}`} label="MRP" inputMode="decimal" value={form.mrp} error={errors.mrp} onChange={(e) => setForm({ ...form, mrp: e.target.value })} />
        <label className="flex min-h-11 items-center gap-3 md:mt-7"><input type="checkbox" className="size-5" checked={form.active} onChange={(e) => setForm({ ...form, active: e.target.checked })} />On sale</label>
        <Button type="submit" tone="secondary" className="md:mt-7" busy={save.isPending} aria-label={`Save ${label}`}>Save</Button>
      </form>
    </li>
  );
}
