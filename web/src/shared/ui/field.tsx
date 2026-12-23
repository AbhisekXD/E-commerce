import type { InputHTMLAttributes, ReactNode, SelectHTMLAttributes, TextareaHTMLAttributes } from "react";
import { cx } from "../lib/cx";

const control = "w-full rounded-sm border border-field bg-white px-3 text-base text-ink hover:border-ink aria-invalid:border-danger aria-invalid:border-2 disabled:bg-plate disabled:text-muted";

interface Shared { id: string; label: string; hint?: string | undefined; error?: string | undefined; hideLabel?: boolean; wrapClass?: string }

const described = (id: string, hint?: string, error?: string) =>
  ({ "aria-invalid": error ? true : undefined, "aria-describedby": cx(hint && `${id}-hint`, error && `${id}-error`) || undefined });

function Wrap({ id, label, hint, error, hideLabel, wrapClass, optional, children }: Shared & { optional: boolean; children: ReactNode }) {
  return (
    <div className={cx("min-w-0", wrapClass)}>
      <label htmlFor={id} className={hideLabel ? "sr-only" : "mb-1.5 block text-sm font-semibold"}>
        {label}{optional && <span className="font-normal text-muted"> (optional)</span>}
      </label>
      {children}
      {hint && <p id={`${id}-hint`} className="mt-1.5 text-sm text-muted">{hint}</p>}
      {error && <p id={`${id}-error`} className="mt-1.5 text-sm font-medium text-danger">{error}</p>}
    </div>
  );
}

type WithOptional = { optional?: boolean };

export function TextField({ label, hint, error, hideLabel, wrapClass, optional = false, className, ...input }:
  Shared & WithOptional & InputHTMLAttributes<HTMLInputElement>) {
  return (
    <Wrap {...{ id: input.id, label, hint, error, optional }} hideLabel={hideLabel ?? false} wrapClass={wrapClass ?? ""}>
      <input {...described(input.id, hint, error)} {...input} className={cx(control, "h-11", className)} />
    </Wrap>
  );
}

export function TextArea({ label, hint, error, wrapClass, optional = false, ...area }:
  Shared & WithOptional & TextareaHTMLAttributes<HTMLTextAreaElement>) {
  return (
    <Wrap {...{ id: area.id, label, hint, error, optional }} wrapClass={wrapClass ?? ""}>
      <textarea rows={5} {...described(area.id, hint, error)} {...area} className={cx(control, "py-2.5")} />
    </Wrap>
  );
}

export function SelectField({ label, hint, error, hideLabel, wrapClass, optional = false, children, className, ...select }:
  Shared & WithOptional & SelectHTMLAttributes<HTMLSelectElement>) {
  return (
    <Wrap {...{ id: select.id, label, hint, error, optional }} hideLabel={hideLabel ?? false} wrapClass={wrapClass ?? ""}>
      <select {...described(select.id, hint, error)} {...select} className={cx(control, "h-11", className)}>{children}</select>
    </Wrap>
  );
}
