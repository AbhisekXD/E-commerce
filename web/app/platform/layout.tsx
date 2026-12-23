import type { Metadata } from "next";
import type { ReactNode } from "react";
import { DeskShell } from "@/features/shell";
import { requirePlatform } from "@/shared/server/session";

export const metadata: Metadata = { title: { default: "Platform desk", template: "%s, Platform desk" }, robots: { index: false } };

export default async function PlatformLayout({ children }: { children: ReactNode }) {
  await requirePlatform("/platform");
  return (
    <DeskShell title="Platform" subtitle="Platform desk" back={null}
      links={[{ href: "/platform", label: "Overview", icon: "summary" }, { href: "/platform/shops", label: "Shops", icon: "shops" }]}>
      {children}
    </DeskShell>
  );
}
