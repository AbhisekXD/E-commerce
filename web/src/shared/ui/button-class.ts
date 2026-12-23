import { cx } from "../lib/cx";

export type ButtonTone = "primary" | "secondary" | "quiet" | "danger";
const tones: Record<ButtonTone, string> = {
  primary: "bg-brand text-white hover:bg-brand-deep",
  secondary: "border border-field bg-white text-ink hover:border-ink hover:bg-plate",
  quiet: "hover:bg-plate",
  danger: "border border-danger bg-white text-danger hover:bg-danger-wash",
};

/** Two classes for one property are decided by the order of the stylesheet, so a default steps aside when the caller sets its own. */
const unless = (own: RegExp, className = "", standard: string) => (own.test(className) ? undefined : standard);

export const buttonClass = (tone: ButtonTone = "primary", className?: string) => cx(
  "inline-flex min-h-11 items-center justify-center gap-2 rounded-sm py-2 font-semibold whitespace-nowrap [&_svg]:shrink-0",
  unless(/(^|\s)px-/, className, "px-5"), unless(/(^|\s)text-(sm|lg)/, className, "text-base"),
  "transition-colors duration-150 active:translate-y-px disabled:opacity-50 aria-disabled:opacity-50",
  tones[tone], className);
