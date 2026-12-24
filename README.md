# Multi-tenant shop

Many shops on one platform: a Spring Boot modular monolith (`src/`), a live-update service (`shop-realtime/`) and a
Next.js web app (`web/`). Progress, decisions and open points are in [PHASES.md](PHASES.md), the API in
[docs/api-contract.md](docs/api-contract.md) and `/swagger-ui.html`, the design rules in [web/DESIGN.md](web/DESIGN.md).

## Run it on this PC

Needs Docker, JDK 25 and Node 22 or newer.

1. Copy `.env.example` to `.env` and give every value a random string. Razorpay may stay empty: only cash on delivery is offered then.
2. Copy `web/.env.example` to `web/.env.local`. Take the shared values from `.env`; `KEYCLOAK_CLIENT_SECRET` is the local default of the client `shop-web` in `keycloak/shop-realm.json` (the part after the colon).
3. Start everything, and stop it later with `-Stop`:

   ```powershell
   .\scripts\start-local.ps1
   ```

   From IntelliJ: choose the run configuration **Shop API (local)**. The plain `ShopApplication` one stops with "Failed to
   configure a DataSource", because the database settings are in the profile `local`. The script and IntelliJ both use port 8080,
   so run only one of them.

4. Once, for demo products in both shops (Git Bash):

   ```bash
   TEST_USER_PASSWORD=<password> node --env-file=.env scripts/seed-demo.mjs
   ```

   Add `--fresh` to replace demo products that already exist. The photos are from Unsplash; sources are in
   `scripts/demo-photos/CREDITS.md`.

| Who | Where | Local test user |
| --- | --- | --- |
| Visitor | http://shop-a.localhost:3000, http://shop-b.localhost:3000 | none |
| Buyer | same address | `customer-a@shop.test`, `customer-b@shop.test` |
| Seller | `/seller` in the shop | `admin-a@shop.test`, `admin-b@shop.test`, staff: `staff-a@shop.test` |
| Platform admin | http://localhost:3000/platform | `platform@shop.test` |

The test users and their password are in `keycloak/shop-realm.json`. They exist for local use only; the production realm is
made without them (`scripts/production-realm.mjs`).

## Checks

| What | Command |
| --- | --- |
| Backend: unit, integration, coverage | `./mvnw verify` (with little memory add `-Dit.forks=1`) |
| Realtime | `./mvnw -f shop-realtime/pom.xml verify` |
| Web | in `web/`: `npm run lint`, `npm run typecheck`, `npm test`, `npm run build` |
| API flow | `scripts/postman.sh`, then Newman with the folder `Flows` |
| Load | `load/browse.js`, `load/flash-sale.js` with k6 |

Deployment to k3s: [k8s/README.md](k8s/README.md).
