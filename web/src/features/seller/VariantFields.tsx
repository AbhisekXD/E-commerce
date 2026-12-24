import { TextField } from "@/shared/ui";
import { suggestSku, type Combination, type DraftVariant, type FormErrors } from "./productForm";

interface Props {
  combo: Combination; value: DraftVariant; slug: string; errors: FormErrors;
  /** Shows a checkbox to leave this combination out. */
  optional: boolean; onChange: (p: Partial<DraftVariant>) => void;
}

/** One line of item code, price, MRP and stock for a combination that does not exist yet. */
export function VariantFields({ combo: c, value: v, slug, errors, optional, onChange }: Props) {
  const id = (f: string) => `variant-${c.key}-${f}`;
  const cell = (f: "price" | "mrp" | "stock", label: string) => (
    <TextField id={id(f)} label={label} inputMode={f === "stock" ? "numeric" : "decimal"} value={v[f]} disabled={!v.include} error={errors[id(f)]} onChange={(e) => onChange({ [f]: e.target.value })} />
  );
  return (
    <li className="py-4">
      <fieldset className="grid grid-cols-2 gap-3 md:grid-cols-[minmax(8rem,1.2fr)_minmax(9rem,1.6fr)_6.5rem_6.5rem_6rem] md:gap-4">
        <legend className="sr-only">{c.label}</legend>
        <div className="col-span-2 flex items-center md:col-span-1 md:pt-7">
          {optional
            ? <label className="flex min-h-11 items-center gap-3 font-semibold"><input type="checkbox" className="size-5" checked={v.include} onChange={(e) => onChange({ include: e.target.checked })} />{c.label}</label>
            : <span className="font-semibold">{c.label}</span>}
        </div>
        <TextField id={id("sku")} label="Item code" wrapClass="col-span-2 md:col-span-1" placeholder={suggestSku(slug, c)} value={v.sku} disabled={!v.include} error={errors[id("sku")]} onChange={(e) => onChange({ sku: e.target.value })} />
        {cell("price", "Price")}{cell("mrp", "MRP")}{cell("stock", "Stock")}
      </fieldset>
    </li>
  );
}
