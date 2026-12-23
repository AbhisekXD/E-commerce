"use client";
import { usePathname, useRouter } from "next/navigation";
import { useTransition } from "react";
import { SelectField } from "@/shared/ui";
import { sorts, type Sort } from "./sorts";

export function SortMenu({ value }: { value: Sort }) {
  const router = useRouter();
  const path = usePathname();
  const [pending, start] = useTransition();
  return (
    <SelectField id="sort" label="Sort by" wrapClass="w-52" value={value} aria-busy={pending}
      onChange={(e) => start(() => router.push(e.target.value === "newest" ? path : `${path}?sort=${e.target.value}`, { scroll: false }))}>
      {Object.entries(sorts).map(([v, label]) => <option key={v} value={v}>{label}</option>)}
    </SelectField>
  );
}
