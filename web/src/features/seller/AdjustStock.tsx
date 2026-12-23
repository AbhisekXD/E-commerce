"use client";
import { useMutation } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { http } from "@/shared/api/http";
import type { InventoryRow } from "@/shared/api/types";
import { listed, number } from "@/shared/lib/format";
import { Button, Dialog, SelectField, TextField, toast } from "@/shared/ui";

const reasons = ["New delivery", "Customer return", "Damaged", "Count correction"];

export function AdjustStock({ row }: { row: InventoryRow }) {
  const router = useRouter();
  const [open, setOpen] = useState(false);
  const [direction, setDirection] = useState<"add" | "remove">("add");
  const [units, setUnits] = useState("");
  const [reason, setReason] = useState(reasons[0] ?? "");
  const [error, setError] = useState<string>();
  const amount = /^[1-9]\d{0,5}$/.test(units) ? Number(units) : null;
  const delta = (amount ?? 0) * (direction === "add" ? 1 : -1);
  const adjust = useMutation({
    mutationFn: () => http(`/api/admin/inventory/${row.variantId}/adjust`, { method: "POST", body: { delta, reason } }),
    onSuccess: () => { setOpen(false); setUnits(""); toast.ok("Stock updated"); router.refresh(); },
  });
  const submit = () => {
    const problem = amount === null ? "Enter a whole number above 0" : row.available + delta < 0 ? `Only ${number(row.available)} can be removed` : undefined;
    setError(problem);
    if (!problem && !adjust.isPending) adjust.mutate();
  };
  return (
    <>
      <Button tone="secondary" aria-label={`Adjust stock of ${listed(row.productName, row.label)}`} onClick={() => setOpen(true)}>Adjust</Button>
      <Dialog open={open} onOpenChange={setOpen} title="Adjust stock" description={`${listed(row.productName, row.label)}. ${number(row.available)} available now.`}>
        <form noValidate className="space-y-5" onSubmit={(e) => { e.preventDefault(); submit(); }}>
          <fieldset className="flex gap-6">
            <legend className="mb-1 text-sm font-semibold">Change</legend>
            {(["add", "remove"] as const).map((d) => <label key={d} className="flex min-h-11 items-center gap-2"><input type="radio" name="direction" className="size-5" checked={direction === d} onChange={() => setDirection(d)} />{d === "add" ? "Add units" : "Remove units"}</label>)}
          </fieldset>
          <TextField id="units" label="Units" inputMode="numeric" value={units} error={error} hint={amount !== null && row.available + delta >= 0 ? `New stock: ${number(row.available + delta)}` : undefined} onChange={(e) => setUnits(e.target.value)} />
          <SelectField id="reason" label="Reason" value={reason} onChange={(e) => setReason(e.target.value)}>{reasons.map((r) => <option key={r}>{r}</option>)}</SelectField>
          <div className="flex justify-end gap-3"><Button tone="secondary" onClick={() => setOpen(false)}>Close</Button><Button type="submit" busy={adjust.isPending}>Update stock</Button></div>
        </form>
      </Dialog>
    </>
  );
}
