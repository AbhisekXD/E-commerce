"use client";
import type { PaymentMethod } from "@/shared/api/types";
import { cx } from "@/shared/lib/cx";
import { methods } from "./pay";

export function MethodPicker({ value, onChange }: { value: PaymentMethod; onChange: (m: PaymentMethod) => void }) {
  return (
    <div className="space-y-3">
      {methods.map((m) => (
        <label key={m.value} className={cx("flex items-start gap-3 rounded-sm border-2 px-4 py-3 has-focus-visible:outline-3 has-focus-visible:outline-offset-2 has-focus-visible:outline-ink",
          value === m.value ? "border-brand bg-brand-wash" : "border-line hover:border-field")}>
          <input type="radio" name="payment-method" className="mt-1 size-5" checked={value === m.value} onChange={() => onChange(m.value)} />
          <span><span className="block font-semibold">{m.label}</span><span className="block text-sm text-muted">{m.hint}</span></span>
        </label>
      ))}
    </div>
  );
}
