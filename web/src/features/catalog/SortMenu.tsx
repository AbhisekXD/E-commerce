"use client";
import { useRouter } from "next/navigation";
import { useTransition } from "react";
import { SelectField } from "@/shared/ui";
import { sorts, type Sort } from "./sorts";

export function SortMenu({ value }: { value: Sort }) {
  const router = useRouter();
  const [pending, start] = useTransition();
  return (
    <SelectField id="sort" label="Sort by" wrapClass="w-52" value={value} aria-busy={pending}
      onChange={(e) => {
        const url = new URL(location.href);
        url.searchParams.delete("page");
        if (e.target.value === "newest") url.searchParams.delete("sort"); else url.searchParams.set("sort", e.target.value);
        start(() => router.push(url.pathname + url.search, { scroll: false }));
      }}>
      {Object.entries(sorts).map(([v, label]) => <option key={v} value={v}>{label}</option>)}
    </SelectField>
  );
}
