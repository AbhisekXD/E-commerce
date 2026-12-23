import "@fontsource-variable/anek-latin/wdth.css";
import type { Metadata, Viewport } from "next";
import type { ReactNode } from "react";
import { QueryProvider } from "@/providers/QueryProvider";
import { Toaster } from "@/shared/ui";
import "./globals.css";

export const metadata: Metadata = { title: "Shop" };
export const viewport: Viewport = { width: "device-width", initialScale: 1 };

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="en-IN">
      <body className="flex min-h-dvh flex-col">
        <QueryProvider>{children}<Toaster /></QueryProvider>
      </body>
    </html>
  );
}
