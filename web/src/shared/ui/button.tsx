import type { ButtonHTMLAttributes } from "react";
import { LoaderCircle } from "lucide-react";
import { cx } from "../lib/cx";

export type ButtonTone = "primary" | "secondary" | "quiet" | "danger";
const tones: Record<ButtonTone, string> = {
  primary: "bg-brand text-white hover:bg-brand-deep",
  secondary: "border border-field bg-white text-ink hover:border-ink hover:bg-plate",
  quiet: "text-ink hover:bg-plate",
  danger: "border border-danger bg-white text-danger hover:bg-danger-wash",
};

export const buttonClass = (tone: ButtonTone = "primary", className?: string) => cx(
  "inline-flex min-h-11 items-center justify-center gap-2 rounded-sm px-5 py-2 text-base font-semibold whitespace-nowrap",
  "transition-colors duration-150 active:translate-y-px disabled:opacity-50 aria-disabled:opacity-50",
  tones[tone], className);

interface Props extends ButtonHTMLAttributes<HTMLButtonElement> { tone?: ButtonTone; busy?: boolean }

/** While busy it keeps its label and focus, and ignores further clicks. */
export function Button({ tone, busy = false, className, children, onClick, type = "button", ...rest }: Props) {
  return (
    <button {...rest} type={type} aria-disabled={busy || undefined} aria-busy={busy || undefined}
      onClick={(e) => { if (busy) e.preventDefault(); else onClick?.(e); }}
      className={buttonClass(tone, className)}>
      {busy && <LoaderCircle aria-hidden className="size-4 animate-spin" />}
      {children}
    </button>
  );
}
