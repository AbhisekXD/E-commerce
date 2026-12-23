import type { NextConfig } from "next";

const media = new URL(process.env.MEDIA_ORIGIN ?? "http://localhost:9000");

const config: NextConfig = {
  output: "standalone",
  outputFileTracingRoot: __dirname,
  reactStrictMode: true,
  poweredByHeader: false,
  // The ingress and CDN compress. Compressing here would hold back the live event stream.
  compress: false,
  images: {
    formats: ["image/avif", "image/webp"],
    remotePatterns: [
      { protocol: media.protocol === "https:" ? "https" : "http", hostname: media.hostname, port: media.port },
    ],
  },
  // Notifications of the API link to /orders/{id}; the pages live under /account.
  redirects: () => Promise.resolve([{ source: "/orders/:id(\\d+)", destination: "/account/orders/:id", permanent: false }]),
  experimental: { optimizePackageImports: ["lucide-react", "radix-ui"] },
};

export default config;
