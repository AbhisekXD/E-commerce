import type { Metadata } from "next";
import Link from "next/link";
import { buttonClass, MessagePage, SignOutButton } from "@/shared/ui";

export const metadata: Metadata = { title: "No access", robots: { index: false } };

export default function NoAccess() {
  return (
    <MessagePage title="This account has no access here" actions={<><Link href="/" className={buttonClass()}>Go to the shop</Link><SignOutButton /></>}>
      An account belongs to one shop and one role. Sign out and use the account made for this page.
    </MessagePage>
  );
}
