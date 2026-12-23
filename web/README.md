# Shop web

Next.js 15 storefront, buyer account, seller desk (`/seller`) and platform desk (`/platform`). Design rules: [DESIGN.md](DESIGN.md).

## Run

Needs the API on 8080, Keycloak on 8180 and MinIO on 9000. shop-realtime on 8090 is optional: without it, pages load without live updates.

1. Copy `.env.example` to `.env.local` and fill in the empty values. They must match the services:

   | Variable | Where the value comes from |
   | --- | --- |
   | `INTERNAL_API_TOKEN` | `INTERNAL_API_TOKEN` of the API |
   | `KEYCLOAK_CLIENT_SECRET` | secret of the client `shop-web` (`SHOP_WEB_CLIENT_SECRET`, or the local default in `keycloak/shop-realm.json`) |
   | `LIVE_TICKET_SECRET` | `LIVE_TICKET_SECRET` of shop-realtime; the text itself is the key, it is not decoded |
   | `REVALIDATE_SECRET` | `REVALIDATE_SECRET` of the API |
   | `AUTH_SECRET` | your own random value |

2. `npm ci`, then `npm run dev`.
3. Open `http://shop-a.localhost:3000`. Each host is its own shop; `localhost` alone has only `/platform`.

`npm run build` and `npm start` run the production build the way the container does. Set `MEDIA_ORIGIN` for the build too if pictures do not come from `http://localhost:9000`:
the list of allowed picture hosts is fixed at build time. Photo upload goes from the browser straight to storage, so the bucket must allow
`PUT` from the shop's address (CORS).

## Without the backend

`npm run mock:api` starts a test double of the API on port 4010 with invented products. Point `API_INTERNAL_URL`,
`LIVE_INTERNAL_URL` and `MEDIA_ORIGIN` at `http://localhost:4010` to use it. The app never uses it on its own.

## Checks

`npm run typecheck`, `npm run lint`, `npm run test:coverage` (80% lines), and `npm run e2e`. `npx playwright test -c playwright.keycloak.config.ts`
tests the real login against the local Keycloak. `npx playwright test -c playwright.real.config.ts` walks through buyer, seller and
platform journeys on the running stack (after `npm run build`, with the variables of the root `.env` in the environment); it leaves test
orders, a hidden product and a closed shop behind. The browser tests use the installed Chrome, the
mock API and a build made with `MEDIA_ORIGIN=http://localhost:4010`.

## How it fits together

- `middleware.ts` turns the host into a shop and rewrites `/p/x` to `/{shopId}/p/x`, so nothing cached can cross shops.
- Product data is cached per shop, so repeat views do not call the API. The finished HTML is not cached: Next.js 15.5 looks up its page
  cache with the address before the rewrite, so it never finds these pages. Next.js 16 uses the rewritten address; the pages already ask for it.
- Stock, cart and login state are loaded in the browser.
- The browser calls `/api/proxy/*`; the access token and the internal token are added on the server only.
- `POST /api/revalidate` with body `{"tenantId", "slug"}` and header `x-signature` (hex HMAC-SHA256 of the raw body, key `REVALIDATE_SECRET`) refreshes a product's pages.
