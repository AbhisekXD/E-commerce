"use client";
import type { ButtonHTMLAttributes } from "react";
import { LoaderCircle } from "lucide-react";
import { buttonClass, type ButtonTone } from "./button-class";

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
