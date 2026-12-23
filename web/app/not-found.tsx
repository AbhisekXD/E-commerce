import Link from "next/link";
import { buttonClass, MessagePage } from "@/shared/ui";

export default function NotFound() {
  return (
    <MessagePage title="Page not found" actions={<Link href="/" className={buttonClass()}>Go to the shop</Link>}>
      The address may be mistyped, or the product is no longer sold.
    </MessagePage>
  );
}
