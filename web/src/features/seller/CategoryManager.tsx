"use client";
import { useMutation } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { http } from "@/shared/api/http";
import type { Category } from "@/shared/api/types";
import { Button, ConfirmDialog, Dialog, Empty, TextField, toast } from "@/shared/ui";

export function CategoryManager({ categories }: { categories: Category[] }) {
  const router = useRouter();
  const [name, setName] = useState("");
  const [error, setError] = useState<string>();
  const [renaming, setRenaming] = useState<Category | null>(null);
  const [removing, setRemoving] = useState<Category | null>(null);
  const done = (text: string) => () => { toast.ok(text); router.refresh(); };

  const add = useMutation({ mutationFn: (n: string) => http("/api/admin/categories", { method: "POST", body: { name: n } }), onSuccess: () => { setName(""); done("Category added")(); } });
  const rename = useMutation({ mutationFn: (c: Category) => http(`/api/admin/categories/${c.id}`, { method: "PATCH", body: { name: c.name.trim() } }), onSuccess: () => { setRenaming(null); done("Category renamed")(); } });
  const remove = useMutation({ mutationFn: (c: Category) => http(`/api/admin/categories/${c.id}`, { method: "DELETE" }), onSuccess: done("Category deleted"), onSettled: () => setRemoving(null) });

  return (
    <div className="max-w-3xl">
      <form noValidate className="flex items-end gap-3" onSubmit={(e) => {
        e.preventDefault();
        setError(name.trim() ? undefined : "Enter a name");
        if (name.trim() && !add.isPending) add.mutate(name.trim());
      }}>
        <TextField id="new-category" label="New category" wrapClass="w-full" maxLength={100} value={name} error={error} onChange={(e) => setName(e.target.value)} />
        <Button type="submit" busy={add.isPending} className={error ? "mb-7" : ""}>Add</Button>
      </form>
      {categories.length === 0
        ? <Empty title="No categories yet">Add the first one above. Products need a category.</Empty>
        : <ul role="list" className="mt-6 panel divide-y divide-line overflow-hidden">
            {categories.map((c) => (
              <li key={c.id} className="flex flex-wrap items-center gap-2 py-2 pr-2 pl-4 sm:pl-5">
                <span className="min-w-0 flex-1 basis-40 font-medium [overflow-wrap:anywhere]">{c.name}</span>
                <Button tone="quiet" className="px-3" aria-label={`Rename ${c.name}`} onClick={() => setRenaming(c)}>Rename</Button>
                <Button tone="quiet" className="px-3 text-danger" aria-label={`Delete ${c.name}`} onClick={() => setRemoving(c)}>Delete</Button>
              </li>
            ))}
          </ul>}
      <Dialog open={!!renaming} onOpenChange={() => setRenaming(null)} title="Rename category">
        {renaming && (
          <form onSubmit={(e) => { e.preventDefault(); if (renaming.name.trim() && !rename.isPending) rename.mutate(renaming); }}>
            <TextField id="rename" label="Name" required maxLength={100} value={renaming.name} onChange={(e) => setRenaming({ ...renaming, name: e.target.value })} />
            <div className="mt-6 flex justify-end"><Button type="submit" busy={rename.isPending}>Rename</Button></div>
          </form>
        )}
      </Dialog>
      <ConfirmDialog open={!!removing} onOpenChange={() => setRemoving(null)} title={`Delete ${removing?.name ?? ""}?`} description="Only a category without products can be deleted."
        confirm="Delete" cancel="Keep" busy={remove.isPending} onConfirm={() => { if (removing) remove.mutate(removing); }} />
    </div>
  );
}
