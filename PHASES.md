# Phase tracking

Status: TODO, WIP, DONE (all gates green), PARTIAL (what is missing is listed under the phase).
"Verification" holds only results that were actually observed.

| Phase | Tasks | Status | Tests | Verification |
| --- | --- | --- | --- | --- |
| 1. Foundation | skeleton, common module, V1-V3 with RLS, local profile, Testcontainers base | DONE | 87 unit, 13 integration, 0 failures | `./mvnw verify` BUILD SUCCESS, coverage gate met. Compose DB: no tables before; V1-V3 after, RLS enabled and forced on all 7 tenant tables |
| 2. Tenancy and identity | tenant filter, tenant-aware transactions, resource server, customers, shop onboarding | DONE | 101 unit, 28 integration in total, 0 failures | `./mvnw verify` BUILD SUCCESS, coverage gate met. Live on compose: shop chosen by host, a token of shop A is 200 on A and 403 on B, platform API 403 for customers |
| 3. Catalog, inventory, media | product and variants API, stock locking and gate, MinIO uploads and resizing, V4-V5 | DONE | 155 unit, 66 integration in total, 0 failures | `./mvnw verify` BUILD SUCCESS, coverage gate met. 200 parallel reservations for 50 units: exactly 50 held |
| 4. Events | outbox, Kafka relay and consumers, Mongo, Elasticsearch, cache, Bloom, V6-V7 | DONE | part of the final 205 unit, 130 integration, 0 failures | Live on compose: every outbox event published, all photos resized, a search with a typo finds the product and the other shop does not see it |
| 5. Selling | cart, wishlist, stock gate, checkout, orders, payments, webhooks, V8-V10 | PARTIAL | 171 unit, 93 integration in total, 0 failures | `./mvnw verify` BUILD SUCCESS, coverage gate met. 200 buyers, 50 units: 50 orders, 150 refused, stock 0. The declined-attempt change after that was checked with the order, payment and concurrency tests only |
| 6. Edge of the API | realtime SSE service, rate limits, bulkheads, OpenAPI, Postman | DONE | API: part of the final numbers. Realtime: 15 unit, 7 integration, 0 failures | `shop-realtime` verify BUILD SUCCESS. Postman flow through Newman: 9 of 9 checks |
| 7. Web | Next.js: public pages, buyer account, seller area, platform admin | DONE | 114 unit, 37 browser tests on mock data; before the redesign also 3 real login, 3 on the running system | Lint, types and production build clean. On the running system: an order from search to delivery, a seller's product with photo, a new shop opened and closed. After the redesign: the pages of all roles, except the join page, looked at by eye on desktop and phone, on the running system |
| 8. Operations | k3s manifests, sizing, CI, k6 | PARTIAL | | All three images build and start. A k3s 1.31 API server accepted the manifests in a dry run |

Final backend run on 2026-12-24: `./mvnw verify` BUILD SUCCESS, 205 unit and 130 integration tests, 0 failures, coverage gate met.
Compose DB: V1-V3 before, V4-V10 applied at the first start of the full system; 22 tables with forced RLS, 4 without by design.
V11 on the compose DB: before and after 17 products, 40 variants, 40 stock rows, 8 orders (2 paid, 6 delivered) and 8
reservations; nothing marked as deleted, both unique indexes now cover existing rows only.
k6, product browsing with 100 users for about 50 s on this PC: 2,313 of 2,313 checks, no errors, p95 about 100 ms.

## Decisions

Chosen by the owner:

| Topic | Decision |
| --- | --- |
| Java | 25 instead of 21, because `ScopedValue` is only a preview API in 21 |
| Migrations | tenant-first and renumbered (mapping below) |
| DB roles | `shop_app` and `shop_platform` are created by Flyway; the app never logs in as the owner |
| Reviews | 2026-12-23: build all phases without stopping for review; unclear points are decided here and recorded |
| Areas and roles | admin = `PLATFORM_ADMIN`, seller = `SHOP_ADMIN` (`SHOP_STAFF` for orders and stock), buyer = `CUSTOMER`, plus public pages without login |
| Wishlist | added to the scope; the doc only mentions it in passing |

Chosen during the build, open to change:

| Topic | Decision | Why |
| --- | --- | --- |
| Spring Boot | 3.5.16 instead of 3.3.5 | Java 25 support |
| Toolchain | Maven finds JDK 25 itself | the default `java` on this PC is 27 and stays untouched |
| Compose | `docker-compose.yml` unchanged, additions in `docker-compose.override.yml` | `minio/minio` and `minio/mc` can no longer be pulled from Docker Hub; port 6379 is used by a Windows Redis service |
| New customers | the backend attaches a self-registered user to the shop they signed up on | otherwise their token has no `tenant` claim and every call is refused |
| Tenant foreign keys | composite `(tenant_id, id)` | foreign-key checks bypass RLS |
| Windows socket folder | Maven profile sets `jdk.net.unixdomain.tmpdir` to `target/` | Java cannot open its internal socket in this user profile's temp folder |
| Module names | `customer` and `catalog`, not `user` and `product` | the doc's module table and Keycloak section |
| Declined payment | the order stays payable until the stock hold ends (15 min); the doc cancels it | Razorpay reports every declined attempt while the buyer can still retry, so a successful retry would have been refunded |
| Cash on delivery | the order is `PAID` (confirmed) at once, the money is recorded on delivery | the doc has no separate "confirmed" status |
| Cart | PostgreSQL only, no delayed writes through Redis | simpler, and a cart is never lost |
| Rate limits | own Lua token bucket instead of Bucket4j | the app already runs Lua for stock; no extra client connection. Requests pass when Redis is down |
| Server size | 16 GB instead of 8 GB | the full stack needs about 13 GB |
| Deleted products | the rows stay, hidden, with slug and SKUs freed | orders and stock records refer to them |
| Stock after a refund | automatic when the goods never left; after delivery the seller ticks a box | only the seller knows whether returned goods can be sold |
| Web design | photographs on white, one green for actions, plain type (`web/DESIGN.md`) | the owner found the first design too basic and the second one machine-made |
| Demo products | remade with 22 Unsplash photos, approved by the owner; the old ones are soft-deleted | drawings looked artificial |
| Live streams | `/live` on each shop's own host | no cross-origin requests |

## Open points

- Payments: Razorpay was tested against a local fake only. Stripe and encrypted per-shop keys in the database are not built; per-shop keys come from configuration.
- Images: WebP and AVIF are stored but not resized. Originals keep their EXIF data and are public.
- Catalog: a new option (such as Colour for a product that only has Size) cannot be added to an existing product; new values and combinations can.
- Catalog: photos and description of a deleted product stay in storage.
- Catalog: no endpoints to reorder photos or save addresses; MRP and category cannot be cleared.
- Orders: a cash-on-delivery parcel that the buyer refuses at the door can only be marked as delivered; there is no "returned" step.
- Web: the API does not tell the web app about changes, so changes made outside the web app can be up to 10 minutes old on public pages.
- Search: no command to rebuild the whole Elasticsearch index.
- Load: the 5,000-user and flash-sale k6 runs were not done; overselling is covered by the 200-buyer integration test.
- Operations: the app was never run through PgBouncer (used only in k3s); try it before the first deployment.
- Operations: nothing has run in a live cluster; the CI workflow has not run on GitHub; no staging overlay, dashboards, Sonar or off-site backups.
- Production: SMTP must be set up for email verification, and each new shop's address must be added to the Keycloak client `shop-web`.

## Migration mapping

| This repo | Doc |
| --- | --- |
| V1 tenants and roles | V12, V13 |
| V2 customers | V1, V12, V13 |
| V3 catalog | V2, V12, V13 |

Later migrations are created with `tenant_id` and RLS from the start.

V11 (2026-12-24): removed products, unique slug and SKU only among products that still exist.

Migration numbers reserved: V4 inventory, V5 media, V6 outbox and consumers, V7 notifications, V8 cart and wishlist,
V9 orders, V10 payments.
