import type { AnchorHTMLAttributes } from "react";

/** A full page load on purpose: for routes that leave the site (sign-in) or must ask the server again. */
export function ServerLink({ children, ...rest }: AnchorHTMLAttributes<HTMLAnchorElement> & { href: string }) {
  return <a {...rest}>{children}</a>;
}
