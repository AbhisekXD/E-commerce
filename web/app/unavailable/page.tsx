import type { Metadata } from "next";
import { buttonClass, MessagePage, ServerLink } from "@/shared/ui";

export const metadata: Metadata = { title: "Back shortly", robots: { index: false } };

export default function Unavailable() {
  return (
    <MessagePage title="The shop is not reachable right now" actions={<ServerLink href="/" className={buttonClass()}>Try again</ServerLink>}>
      This is on our side and usually lasts a few minutes. Your cart is safe.
    </MessagePage>
  );
}
