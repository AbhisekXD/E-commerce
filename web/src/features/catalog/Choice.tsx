"use client";
import { Check } from "lucide-react";
import type { ProductOption, ProductPage, StockMap } from "@/shared/api/types";
import { cx } from "@/shared/lib/cx";
import { luminance, safeSwatch } from "@/shared/lib/theme";
import { isValueAvailable, type Selection } from "./variantMatrix";

/** The size, colour and other choices of a product. */
export function Options({ page, sel, stock, onPick, idPrefix = "option" }:
  { page: ProductPage; sel: Selection; stock: StockMap; onPick: (optionId: number, valueId: number) => void; idPrefix?: string }) {
  return page.options.map((o) => (
    <OptionGroup key={o.id} name={`${idPrefix}-${o.id}`} option={o} selected={sel[o.id]} onPick={(v) => onPick(o.id, v)}
      available={(v) => isValueAvailable(page, sel, o.id, v, stock)} />
  ));
}

function OptionGroup({ name, option, selected, available, onPick }:
  { name: string; option: ProductOption; selected: number | undefined; available: (id: number) => boolean; onPick: (id: number) => void }) {
  const current = option.values.find((v) => v.id === selected);
  return (
    <fieldset className="mt-6">
      <legend className="mb-2.5 text-base"><span className="font-medium">{option.name}</span>{current && <span className="text-muted">: {current.value}</span>}</legend>
      <div className="flex flex-wrap gap-2.5">
        {option.values.map((v) => {
          const on = v.id === selected;
          const ok = available(v.id);
          const swatch = safeSwatch(v.swatch);
          return (
            // Sold-out values stay selectable, so a buyer can still look at them and save them for later.
            <label key={v.id} className={cx(
              "relative grid min-h-11 min-w-11 place-items-center rounded-sm border text-base transition-colors duration-150 has-focus-visible:outline-3 has-focus-visible:outline-offset-2 has-focus-visible:outline-ink",
              swatch ? "p-1" : "px-4",
              on ? (swatch ? "border-ink ring-1 ring-ink" : "border-ink bg-ink text-white") : "border-field bg-white hover:border-ink", !swatch && !ok && (on ? "line-through" : "text-muted line-through"))}>
              <input type="radio" name={name} value={v.id} checked={on} onChange={() => onPick(v.id)} className="sr-only" />
              {swatch
                ? <span className="grid size-9 place-items-center rounded-[2px] border border-ink/20" style={{ background: swatch }}>
                    {on && <Check aria-hidden className={cx("size-5", luminance(swatch) > 0.4 ? "text-ink" : "text-white")} />}
                    {!ok && <span aria-hidden className="absolute inset-1 bg-[linear-gradient(to_top_right,transparent_calc(50%-1.5px),#fff_calc(50%-1.5px),#1b1b19_50%,#fff_calc(50%+1.5px),transparent_calc(50%+1.5px))]" />}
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
