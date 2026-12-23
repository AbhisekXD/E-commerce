import type { Metadata } from "next";
import Link from "next/link";
import { buttonClass, MessagePage } from "@/shared/ui";

export const metadata: Metadata = { title: "No shop here", robots: { index: false } };

export default function ShopNotFound() {
  return (
    <MessagePage title="There is no open shop at this address" actions={<Link href="/platform" prefetch={false} className={buttonClass("secondary")}>Platform desk</Link>}>
      Check the address. If it is correct, the shop is closed at the moment.
    </MessagePage>
  );
}
