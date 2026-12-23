import { money, percentOff } from "../lib/format";
import { cx } from "../lib/cx";

export function Price({ price, mrp, size = "base", from = false }: { price: number; mrp?: number | null; size?: "base" | "lg"; from?: boolean }) {
  const off = percentOff(price, mrp ?? null);
  return (
    <p className={cx("num flex flex-wrap items-baseline gap-x-2.5 gap-y-1", size === "lg" ? "text-2xl" : "text-base")}>
      <span className="font-semibold">{from && <span className="font-normal">From </span>}{money(price)}</span>
      {off > 0 && mrp && (
        <>
          <s className="text-sm text-muted"><span className="sr-only">MRP </span>{money(mrp)}</s>
          <span className="rounded-sm bg-marigold px-1.5 text-sm font-semibold">{off}% off</span>
        </>
      )}
    </p>
  );
}
