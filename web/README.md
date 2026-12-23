# Shop web

Next.js 15 storefront, buyer account, seller desk (`/seller`) and platform desk (`/platform`). Design rules: [DESIGN.md](DESIGN.md).

## Run

1. Copy `.env.example` to `.env.local` and fill it in (the API and Keycloak must run).
2. `npm ci`, then `npm run dev`.
3. Open `http://shop-a.localhost:3000`. Each host is its own shop; `localhost` alone has only `/platform`.

`npm run build` and `npm start` run the production build the way the container does.

## Without the backend

`npm run mock:api` starts a test double of the API on port 4010 with invented products. Point `API_INTERNAL_URL`,
`LIVE_INTERNAL_URL` and `MEDIA_ORIGIN` at `http://localhost:4010` to use it. The app never uses it on its own.

## Checks

`npm run typecheck`, `npm run lint`, `npm run test:coverage` (80% lines), and `npm run e2e`. The browser tests use the installed Chrome, the
mock API and a build made with `MEDIA_ORIGIN=http://localhost:4010`.

## How it fits together

- `middleware.ts` turns the host into a shop and rewrites `/p/x` to `/{shopId}/p/x`, so nothing cached can cross shops.
- Product data is cached per shop, so repeat views do not call the API. The finished HTML is not cached: Next.js 15.5 looks up its page
  cache with the address before the rewrite, so it never finds these pages. Next.js 16 uses the rewritten address; the pages already ask for it.
- Stock, cart and login state are loaded in the browser.
- The browser calls `/api/proxy/*`; the access token and the internal token are added on the server only.
- `POST /api/revalidate` with body `{"tenantId", "slug"}` and header `x-signature` (hex HMAC-SHA256 of the raw body, key `REVALIDATE_SECRET`) refreshes a product's pages.
