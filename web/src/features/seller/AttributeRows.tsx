"use client";
import { Plus, X } from "lucide-react";
import { Button, TextField } from "@/shared/ui";

export interface AttributeRow { key: string; value: string }

export function AttributeRows({ rows, onChange }: { rows: AttributeRow[]; onChange: (rows: AttributeRow[]) => void }) {
  const edit = (i: number, patch: Partial<AttributeRow>) => onChange(rows.map((r, j) => (j === i ? { ...r, ...patch } : r)));
  return (
    <fieldset>
      <legend className="text-sm font-semibold">Details <span className="font-normal text-muted">(optional)</span></legend>
      <p className="mb-3 text-sm text-muted">Facts buyers compare, such as Fabric: Cotton.</p>
      <div className="space-y-3">
        {rows.map((r, i) => (
          <div key={i} className="grid grid-cols-[minmax(0,2fr)_minmax(0,3fr)_2.75rem] gap-2">
            <TextField id={`attr-${i}-key`} label={`Detail ${i + 1} name`} hideLabel placeholder="Fabric" value={r.key} maxLength={60} onChange={(e) => edit(i, { key: e.target.value })} />
            <TextField id={`attr-${i}-value`} label={`Detail ${i + 1} value`} hideLabel placeholder="Cotton" value={r.value} maxLength={500} onChange={(e) => edit(i, { value: e.target.value })} />
            <Button tone="quiet" className="px-0" aria-label={`Remove detail ${i + 1}`} onClick={() => onChange(rows.filter((_, j) => j !== i))}><X aria-hidden className="size-5" /></Button>
          </div>
        ))}
      </div>
      <Button tone="secondary" className="mt-3" onClick={() => onChange([...rows, { key: "", value: "" }])}><Plus aria-hidden className="size-4" />Add a detail</Button>
    </fieldset>
  );
}
