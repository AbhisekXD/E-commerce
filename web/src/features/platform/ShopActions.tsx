"use client";
import { useMutation } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { ApiError, errorText } from "@/shared/api/errors";
import { http } from "@/shared/api/http";
import type { Plan, PlatformShop } from "@/shared/api/types";
import { slugify } from "@/shared/lib/url";
import { plans } from "./plans";
import { Button, ConfirmDialog, Dialog, Notice, SelectField, TextField, toast } from "@/shared/ui";


export function CreateShop() {
  const router = useRouter();
  const [open, setOpen] = useState(false);
  const [form, setForm] = useState({ name: "", slug: "", plan: "BASIC" as Plan });
  const [ownSlug, setOwnSlug] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const create = useMutation({
    mutationFn: () => http<PlatformShop>("/api/platform/tenants", { method: "POST", body: { ...form, name: form.name.trim() } }),
    onSuccess: () => { setOpen(false); setForm({ name: "", slug: "", plan: "BASIC" }); setOwnSlug(false); toast.ok("Shop created"); router.refresh(); },
    onError: (e) => setErrors(
      e instanceof ApiError && e.code === "DUPLICATE_RESOURCE" ? { slug: "Another shop uses this address" }
        : e instanceof ApiError && e.fieldErrors.length > 0 ? Object.fromEntries(e.fieldErrors.map((f) => [f.field, f.message])) : { form: errorText(e) }),
  });
  const submit = () => {
    const found = {
      ...(form.name.trim().length < 2 && { name: "Enter the shop's name" }),
      ...(!/^[a-z0-9]([a-z0-9-]{0,58}[a-z0-9])?$/.test(form.slug) && { slug: "Use small letters, digits and dashes" }),
      ...(/^(www|api|auth|media|admin|live|static)$/.test(form.slug) && { slug: "This address is reserved for the platform" }),
    };
    setErrors(found);
    if (Object.keys(found).length === 0 && !create.isPending) create.mutate();
  };
  return (
    <>
      <Button onClick={() => setOpen(true)}>Create shop</Button>
      <Dialog open={open} onOpenChange={setOpen} title="Create shop">
        <form noValidate className="space-y-5" onSubmit={(e) => { e.preventDefault(); submit(); }}>
          <TextField id="shop-name" label="Name" maxLength={120} value={form.name} error={errors.name} onChange={(e) => setForm({ ...form, name: e.target.value, ...(!ownSlug && { slug: slugify(e.target.value).slice(0, 60) }) })} />
          <TextField id="shop-slug" label="Address" hint="The first part of the shop's web address. It cannot be changed later." maxLength={60} value={form.slug} error={errors.slug} onChange={(e) => { setOwnSlug(true); setForm({ ...form, slug: e.target.value }); }} />
          <SelectField id="shop-plan" label="Plan" value={form.plan} error={errors.plan} onChange={(e) => setForm({ ...form, plan: e.target.value as Plan })}>
            {Object.entries(plans).map(([v, l]) => <option key={v} value={v}>{l}</option>)}
          </SelectField>
          {errors.form && <Notice tone="danger">{errors.form}</Notice>}
          <div className="flex justify-end"><Button type="submit" busy={create.isPending}>Create shop</Button></div>
        </form>
      </Dialog>
    </>
  );
}

export function ToggleShop({ shop }: { shop: PlatformShop }) {
  const router = useRouter();
  const [asking, setAsking] = useState(false);
  const on = shop.status === "ACTIVE";
  const toggle = useMutation({
    mutationFn: () => http(`/api/platform/tenants/${shop.id}/status`, { method: "PATCH", body: { active: !on } }),
    onSuccess: () => { toast.ok(on ? `${shop.name} closed` : `${shop.name} opened`); router.refresh(); },
    onSettled: () => setAsking(false),
  });
  return (
    <>
      <Button tone={on ? "danger" : "secondary"} aria-label={`${on ? "Close" : "Open"} ${shop.name}`} busy={toggle.isPending} onClick={() => (on ? setAsking(true) : toggle.mutate())}>{on ? "Close" : "Open"}</Button>
      <ConfirmDialog open={asking} onOpenChange={setAsking} title={`Close ${shop.name}?`} description="Buyers and staff lose access at once. Nothing is deleted, and the shop can be opened again."
        confirm="Close shop" cancel="Keep open" busy={toggle.isPending} onConfirm={() => toggle.mutate()} />
    </>
  );
}
