import { ImageOff } from "lucide-react";
import Image from "next/image";
import { cx } from "../lib/cx";

interface Props {
  src: string | null | undefined; alt: string; sizes: string; priority?: boolean; className?: string;
  /** Shows the whole photo instead of filling the field. */
  whole?: boolean;
}

/** The frame of every product photo. Without a photo it says so, or shows an icon where the words do not fit. */
export function Plate({ src, alt, sizes, priority = false, className, whole = false }: Props) {
  return (
    <div className={cx("@container relative overflow-hidden bg-plate", !/(^|\s)rounded-/.test(className ?? "") && "rounded-sm", className)}>
      {src
        ? <Image src={src} alt={alt} fill sizes={sizes} priority={priority}
            className={cx("transition-transform duration-500 ease-out group-hover:scale-[1.03]", whole ? "object-contain" : "object-cover")} />
        : (
          <span aria-hidden className="absolute inset-0 grid place-items-center p-1 text-center text-sm leading-tight font-medium text-ink/75">
            <ImageOff className="size-5 @[7rem]:hidden" />
            <span className="hidden @[7rem]:inline">No photo yet</span>
          </span>
        )}
    </div>
  );
}
