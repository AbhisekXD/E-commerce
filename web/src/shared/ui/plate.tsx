import Image from "next/image";
import { cx } from "../lib/cx";

interface Props {
  src: string | null | undefined; alt: string; sizes: string; priority?: boolean; className?: string;
  /** A plain hex colour that tints the field behind the product. */
  tint?: string | null;
}

/** The colour field every product sits on. Without a photo it shows the product's name, never a stock picture. */
export function Plate({ src, alt, sizes, priority = false, className, tint }: Props) {
  return (
    <div className={cx("relative overflow-hidden rounded-sm bg-plate transition-colors duration-300 ease-out", className)}
      style={tint ? { backgroundColor: `color-mix(in oklab, ${tint} 20%, white)` } : undefined}>
      {src
        ? <Image src={src} alt={alt} fill sizes={sizes} priority={priority} className="object-contain mix-blend-multiply" />
        : <span aria-hidden className="absolute inset-0 grid place-items-center p-3 text-center text-sm leading-tight font-medium text-muted [overflow-wrap:anywhere]">No photo yet</span>}
    </div>
  );
}
