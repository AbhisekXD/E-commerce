"use client";
import { useMutation } from "@tanstack/react-query";
import { Plus } from "lucide-react";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { ApiError, errorText } from "@/shared/api/errors";
import { http } from "@/shared/api/http";
import type { AdminProduct } from "@/shared/api/types";
import { plural } from "@/shared/lib/format";
import { Button, Notice, SelectField, TextField, toast } from "@/shared/ui";
import { missingCombinations, readVariants, type DraftVariant, type FormErrors } from "./productForm";
import { VariantFields } from "./VariantFields";

/** Adds a size, a colour or a combination that was not made before. What is on sale already stays as it is. */
export function AddVariants({ product: p }: { product: AdminProduct }) {
  const [open, setOpen] = useState(false);
  if (p.options.length === 0) return <p className="mt-4 text-muted">This product comes in one form. To sell it in sizes or colours, create a new product with options.</p>;
  if (!open) return <Button tone="secondary" className="mt-4" onClick={() => { setOpen(true); requestAnimationFrame(() => document.getElementById("new-value")?.focus()); }}><Plus aria-hidden className="size-5" />Add size, colour or other variant</Button>;
  return <AddForm product={p} close={() => setOpen(false)} />;
}

function AddForm({ product: p, close }: { product: AdminProduct; close: () => void }) {
  const router = useRouter();
  const [optionId, setOptionId] = useState(p.options[0]?.id ?? 0);
  const [value, setValue] = useState("");
  const [swatch, setSwatch] = useState("#1f6f78");
  const [rows, setRows] = useState<Record<string, Partial<DraftVariant>>>({});
  const [errors, setErrors] = useState<FormErrors>({});
  const option = p.options.find((o) => o.id === optionId);
  const name = option?.name.toLowerCase() ?? "";
  const added = value.trim();
  const taken = option?.values.some((v) => v.value.toLowerCase() === added.toLowerCase()) ?? false;
  const coloured = option?.values.some((v) => v.swatch !== null) ?? false;
  const combos = taken ? [] : missingCombinations(p, optionId, value);
  // The new combinations mostly cost what the others do. Without a new value nothing is chosen in advance.
  const usual = p.variants[0];
  const row = (key: string): DraftVariant => ({
    sku: "", price: usual ? String(usual.price) : "", mrp: usual?.mrp ? String(usual.mrp) : "", stock: "0", include: added !== "", ...rows[key],
  });

  const add = useMutation({
    mutationFn: (body: Record<string, unknown>) => http<AdminProduct>(`/api/admin/products/${p.id}/variants`, { method: "POST", body }),
    onSuccess: () => { toast.ok("Variants added"); close(); router.refresh(); },
    onError: (e) => setErrors({ form: e instanceof ApiError && e.code === "DUPLICATE_RESOURCE" ? "An item code is already in use" : errorText(e) }),
  });
  const submit = () => {
    const found: FormErrors = {};
    if (taken) found.value = `This product already has ${added}`;
    const variants = readVariants(combos, row, p.slug, found);
    if (variants.length === 0 && Object.keys(found).length === 0) found.form = `Enter a new ${name} or choose a combination`;
    setErrors(found);
    if (Object.keys(found).length > 0 || !option) return;
    add.mutate({ options: added ? [{ name: option.name, values: [coloured ? { value: added, swatch } : { value: added }] }] : [], variants });
  };

  return (
    <form noValidate aria-labelledby="add-variants" className="mt-6 rounded-sm bg-plate p-4 md:p-6" onSubmit={(e) => { e.preventDefault(); if (!add.isPending) submit(); }}>
      <h3 id="add-variants" className="text-base [font-stretch:100%]">Add variants</h3>
      <div className="mt-4 flex flex-wrap items-start gap-3">
        {p.options.length > 1 && (
          <SelectField id="new-option" label="What is new" wrapClass="w-40" value={optionId} onChange={(e) => { setOptionId(Number(e.target.value)); setValue(""); setErrors({}); }}>
            {p.options.map((o) => <option key={o.id} value={o.id}>{o.name}</option>)}
          </SelectField>
        )}
        <TextField id="new-value" label={`New ${name}`} wrapClass="w-48" maxLength={60} value={value} error={errors.value} onChange={(e) => { setValue(e.target.value); setErrors({}); }} />
        {coloured && <label className="grid gap-1.5 text-sm font-semibold">Swatch<input type="color" className="h-11 w-14 rounded-sm border border-field bg-white p-1" value={swatch} onChange={(e) => setSwatch(e.target.value)} /></label>}
      </div>
      <p className="mt-3 text-sm text-muted">{option?.name} now: {option?.values.map((v) => v.value).join(", ")}</p>
      {combos.length > 0 && (
        <>
          <p className="mt-5">{added ? `${plural(combos.length, "new variant")}. Untick what you do not sell.` : "These combinations are not on sale yet. Tick the ones to add."}</p>
          <ul role="list" className="mt-2 divide-y divide-line border-y border-line">
            {combos.map((c) => <VariantFields key={c.key} combo={c} value={row(c.key)} slug={p.slug} errors={errors} optional onChange={(change) => setRows({ ...rows, [c.key]: { ...rows[c.key], ...change } })} />)}
          </ul>
        </>
      )}
      {errors.form && <Notice tone="danger" className="mt-5">{errors.form}</Notice>}
      <div className="mt-5 flex flex-wrap gap-3">
        <Button type="submit" busy={add.isPending}>Add to product</Button>
        <Button tone="quiet" onClick={close}>Cancel</Button>
      </div>
    </form>
  );
}
