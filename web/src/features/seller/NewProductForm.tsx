"use client";
import { useMutation } from "@tanstack/react-query";
import { Plus, X } from "lucide-react";
import { useRouter } from "next/navigation";
import { useRef, useState } from "react";
import { ApiError, errorText } from "@/shared/api/errors";
import { http } from "@/shared/api/http";
import type { AdminProduct, Category } from "@/shared/api/types";
import { plural } from "@/shared/lib/format";
import { slugify } from "@/shared/lib/url";
import { Button, Notice, SelectField, TextArea, TextField, toast } from "@/shared/ui";
import { AttributeRows } from "./AttributeRows";
import { buildProduct, combinations, emptyVariant, MAX_COMBINATIONS, suggestSku, type DraftOption, type DraftVariant, type FormErrors, type ProductDraft } from "./productForm";

const start: ProductDraft = { name: "", slug: "", categoryId: "", description: "", attributes: [], options: [], variants: {} };

export function NewProductForm({ categories }: { categories: Category[] }) {
  const router = useRouter();
  const [draft, setDraft] = useState(start);
  const [ownSlug, setOwnSlug] = useState(false);
  const [errors, setErrors] = useState<FormErrors>({});
  const [all, setAll] = useState({ price: "", mrp: "", stock: "" });
  const summary = useRef<HTMLDivElement>(null);
  const patch = (p: Partial<ProductDraft>) => setDraft((d) => ({ ...d, ...p }));
  const combos = combinations(draft.options);
  const row = (key: string): DraftVariant => draft.variants[key] ?? emptyVariant;
  const setRow = (key: string, p: Partial<DraftVariant>) => patch({ variants: { ...draft.variants, [key]: { ...row(key), ...p } } });

  const showErrors = (e: FormErrors) => {
    setErrors(e);
    requestAnimationFrame(() => summary.current?.focus());
  };
  const create = useMutation({
    mutationFn: (body: Record<string, unknown>) => http<AdminProduct>("/api/admin/products", { method: "POST", body }),
    onSuccess: (p) => { toast.ok("Product created"); router.push(`/seller/products/${p.id}`); router.refresh(); },
    onError: (e) => {
      const fields = e instanceof ApiError ? Object.fromEntries(e.fieldErrors.map((f) => [f.field, f.message])) : {};
      showErrors(e instanceof ApiError && e.code === "DUPLICATE_RESOURCE"
        ? { slug: "This web address or an item code is already in use" }
        : Object.keys(fields).length > 0 ? fields : { form: errorText(e) });
    },
  });
  const submit = () => {
    const built = buildProduct(draft);
    if ("errors" in built) { showErrors(built.errors); return; }
    setErrors({});
    create.mutate(built.body);
  };
  const applyToAll = () => {
    const filled = Object.fromEntries(Object.entries(all).filter(([, v]) => v !== ""));
    patch({ variants: Object.fromEntries(combos.map((c) => [c.key, { ...row(c.key), ...filled }])) });
  };
  const problems = Object.entries(errors);

  return (
    <form noValidate onSubmit={(e) => { e.preventDefault(); if (!create.isPending) submit(); }} className="space-y-12">
      {problems.length > 0 && (
        <div ref={summary} tabIndex={-1} className="outline-none">
          <Notice tone="danger">
            {problems.length === 1 ? "One thing needs attention" : `${problems.length} things need attention`}
            <ul role="list" className="mt-1 font-normal">
              {problems.slice(0, 6).map(([id, text]) => <li key={id}>{id === "form" ? text : <a className="quiet-link" href={`#${encodeURIComponent(id)}`} onClick={(e) => { e.preventDefault(); document.getElementById(id)?.focus(); }}>{text}</a>}</li>)}
            </ul>
          </Notice>
        </div>
      )}

      <section aria-labelledby="basics" className="max-w-3xl space-y-5">
        <h2 id="basics" className="text-xl">What it is</h2>
        <TextField id="name" label="Name" value={draft.name} error={errors.name} maxLength={200}
          onChange={(e) => patch({ name: e.target.value, ...(!ownSlug && { slug: slugify(e.target.value) }) })} />
        <div className="grid gap-5 sm:grid-cols-2">
          <TextField id="slug" label="Web address" hint={`/p/${draft.slug || "product-name"}`} value={draft.slug} error={errors.slug}
            onChange={(e) => { setOwnSlug(true); patch({ slug: e.target.value }); }} />
          <SelectField id="categoryId" label="Category" value={draft.categoryId} error={errors.categoryId} onChange={(e) => patch({ categoryId: e.target.value })}>
            <option value="" disabled>Choose a category</option>
            {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
          </SelectField>
        </div>
        <TextArea id="description" label="Description" optional value={draft.description} onChange={(e) => patch({ description: e.target.value })} />
        <AttributeRows rows={draft.attributes} onChange={(attributes) => patch({ attributes })} />
      </section>

      <section aria-labelledby="options">
        <h2 id="options" className="text-xl">Options</h2>
        <p className="mt-1 mb-5 max-w-2xl text-muted">Add an option for each choice a buyer makes, such as size or colour. Skip this for a product that comes in one form.</p>
        <OptionEditor options={draft.options} errors={errors} onChange={(options) => patch({ options })} />
      </section>

      <section aria-labelledby="variants-title">
        <h2 id="variants-title" className="text-xl">Price and stock</h2>
        <p className="mt-1 text-muted" id="variants" tabIndex={-1}>{errors.variants ? <span className="font-medium text-danger">{errors.variants}</span> : plural(combos.length, "variant")}</p>
        {combos.length > 1 && combos.length <= MAX_COMBINATIONS && (
          <div className="mt-5 flex flex-wrap items-end gap-3 rounded-sm bg-plate p-4">
            {(["price", "mrp", "stock"] as const).map((f) => (
              <TextField key={f} id={`all-${f}`} label={{ price: "Price", mrp: "MRP", stock: "Stock" }[f]} inputMode="decimal" wrapClass="w-28" value={all[f]} onChange={(e) => setAll({ ...all, [f]: e.target.value })} />
            ))}
            <Button tone="secondary" onClick={applyToAll}>Use for all variants</Button>
          </div>
        )}
        {combos.length <= MAX_COMBINATIONS && (
          <ul role="list" className="mt-5 divide-y divide-line border-y border-line">
            {combos.map((c) => {
              const v = row(c.key);
              const id = (f: string) => `variant-${c.key}-${f}`;
              const cell = (f: "price" | "mrp" | "stock", label: string) => (
                <TextField id={id(f)} label={label} inputMode={f === "stock" ? "numeric" : "decimal"} value={v[f]} disabled={!v.include} error={errors[id(f)]} onChange={(e) => setRow(c.key, { [f]: e.target.value })} />
              );
              return (
                <li key={c.key} className="py-4">
                  <fieldset className="grid grid-cols-2 gap-3 md:grid-cols-[minmax(8rem,1.2fr)_minmax(9rem,1.6fr)_6.5rem_6.5rem_6rem] md:gap-4">
                    <legend className="sr-only">{c.label}</legend>
                    <div className="col-span-2 flex items-center md:col-span-1 md:pt-7">
                      {combos.length > 1
                        ? <label className="flex min-h-11 items-center gap-3 font-semibold"><input type="checkbox" className="size-5" checked={v.include} onChange={(e) => setRow(c.key, { include: e.target.checked })} />{c.label}</label>
                        : <span className="font-semibold">{c.label}</span>}
                    </div>
                    <TextField id={id("sku")} label="Item code" wrapClass="col-span-2 md:col-span-1" placeholder={suggestSku(draft.slug, c)} value={v.sku} disabled={!v.include} error={errors[id("sku")]} onChange={(e) => setRow(c.key, { sku: e.target.value })} />
                    {cell("price", "Price")}{cell("mrp", "MRP")}{cell("stock", "Stock")}
                  </fieldset>
                </li>
              );
            })}
          </ul>
        )}
      </section>

      <div className="flex flex-wrap items-center gap-4">
        <Button type="submit" busy={create.isPending}>Create product</Button>
        <p className="text-sm text-muted">You can add photos on the next page.</p>
      </div>
    </form>
  );
}

function OptionEditor({ options, errors, onChange }: { options: DraftOption[]; errors: FormErrors; onChange: (o: DraftOption[]) => void }) {
  const edit = (i: number, p: Partial<DraftOption>) => onChange(options.map((o, j) => (j === i ? { ...o, ...p } : o)));
  return (
    <div className="space-y-6">
      {options.map((o, i) => {
        const colours = o.values.some((v) => v.swatch !== null);
        const setValue = (k: number, p: Partial<DraftOption["values"][number]>) => edit(i, { values: o.values.map((v, j) => (j === k ? { ...v, ...p } : v)) });
        return (
          <fieldset key={i} className="max-w-3xl border-b border-line pb-6">
            <legend className="sr-only">Option {i + 1}</legend>
            <div className="flex items-end gap-2">
              <TextField id={`option-${i}`} label="Option name" placeholder="Size" wrapClass="w-full max-w-xs" value={o.name} error={errors[`option-${i}`]} onChange={(e) => edit(i, { name: e.target.value })} />
              <Button tone="quiet" className="px-3" aria-label={`Remove option ${o.name || i + 1}`} onClick={() => onChange(options.filter((_, j) => j !== i))}><X aria-hidden className="size-5" /></Button>
            </div>
            <label className="mt-3 flex min-h-11 w-fit items-center gap-3 text-sm"><input type="checkbox" className="size-5" checked={colours} onChange={(e) => edit(i, { values: o.values.map((v) => ({ ...v, swatch: e.target.checked ? (v.swatch ?? "#1f6f78") : null })) })} />Show as colour swatches</label>
            <div className="mt-2 flex flex-wrap gap-3">
              {o.values.map((v, k) => (
                <div key={k} className="flex items-center gap-1">
                  {colours && <input type="color" aria-label={`Colour of ${v.value || `value ${k + 1}`}`} className="h-11 w-11 rounded-sm border border-field bg-white p-1" value={v.swatch ?? "#1f6f78"} onChange={(e) => setValue(k, { swatch: e.target.value })} />}
                  <TextField id={`option-${i}-value-${k}`} label={`Value ${k + 1}`} hideLabel wrapClass="w-32" placeholder={colours ? "Indigo" : "M"} value={v.value} onChange={(e) => setValue(k, { value: e.target.value })} />
                  <Button tone="quiet" className="px-2" aria-label={`Remove value ${v.value || k + 1}`} onClick={() => edit(i, { values: o.values.filter((_, j) => j !== k) })}><X aria-hidden className="size-4" /></Button>
                </div>
              ))}
              <Button tone="secondary" onClick={() => edit(i, { values: [...o.values, { value: "", swatch: colours ? "#1f6f78" : null }] })}><Plus aria-hidden className="size-4" />Add value</Button>
            </div>
          </fieldset>
        );
      })}
      {options.length < 3 && <Button tone="secondary" onClick={() => onChange([...options, { name: "", values: [{ value: "", swatch: null }] }])}><Plus aria-hidden className="size-4" />Add option</Button>}
    </div>
  );
}
