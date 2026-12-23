"use client";
import { useState } from "react";
import { errorText } from "@/shared/api/errors";
import type { PaymentMethod } from "@/shared/api/types";
import { cx } from "@/shared/lib/cx";
import { Notice, Skeletons } from "@/shared/ui";
import { useMethods } from "./pay";

/** The buyer's choice, or the shop's first method until they choose. Null while the methods are unknown. */
export function useMethodChoice() {
  const [picked, setPicked] = useState<PaymentMethod | null>(null);
  const { data } = useMethods();
  const method = data?.find((m) => m.value === picked)?.value ?? data?.[0]?.value ?? null;
  return { method, setMethod: setPicked };
}

export function MethodPicker({ value, onChange }: { value: PaymentMethod | null; onChange: (m: PaymentMethod) => void }) {
  const methods = useMethods();
  if (methods.isError) return <Notice tone="danger">{errorText(methods.error)} <button type="button" className="quiet-link" onClick={() => void methods.refetch()}>Load payment methods again</button></Notice>;
  if (!methods.data) return <Skeletons rows={2} className="h-18" />;
  if (methods.data.length === 0) return <Notice tone="warn">This shop cannot take payments at the moment. Your cart is kept; try again later.</Notice>;
  return (
    <div role="radiogroup" aria-label="Payment method" className="space-y-3">
      {methods.data.map((m) => (
        <label key={m.value} className={cx("flex items-start gap-3 rounded-sm border-2 px-4 py-3 has-focus-visible:outline-3 has-focus-visible:outline-offset-2 has-focus-visible:outline-ink",
          value === m.value ? "border-brand bg-brand-wash" : "border-line hover:border-field")}>
          <input type="radio" name="payment-method" className="mt-1 size-5" checked={value === m.value} onChange={() => onChange(m.value)} />
          <span><span className="block font-semibold">{m.label}</span><span className="block text-sm text-muted">{m.hint}</span></span>
        </label>
      ))}
    </div>
  );
}
