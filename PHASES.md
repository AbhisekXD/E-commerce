# Phase tracking

Status: TODO, WIP, DONE (all gates green), PARTIAL (what is missing is listed under the phase).
"Verification" holds only results that were actually observed.

| Phase | Tasks | Status | Tests | Verification |
| --- | --- | --- | --- | --- |
| 1. Foundation | skeleton, common module, V1-V3 with RLS, local profile, Testcontainers base | DONE | 87 unit, 13 integration, 0 failures | `./mvnw verify` BUILD SUCCESS, coverage gate met. Compose DB: no tables before; V1-V3 after, RLS enabled and forced on all 7 tenant tables |
| 2. Tenancy and identity | tenant filter, tenant-aware transactions, resource server, customers, shop onboarding | DONE | 101 unit, 28 integration in total, 0 failures | `./mvnw verify` BUILD SUCCESS, coverage gate met |
| 3. Catalog, inventory, media | product and variants API, stock locking, MinIO uploads | TODO | | |
| 4. Events | outbox, Kafka relay and consumers, Mongo, Elasticsearch, cache, Bloom | TODO | | |
| 5. Selling | cart, wishlist, stock gate, checkout, orders, payments, webhooks | TODO | | |
| 6. Edge of the API | realtime SSE service, rate limits, bulkheads, OpenAPI, Postman | TODO | | |
| 7. Web | Next.js: public pages, buyer account, seller area, platform admin | TODO | | |
| 8. Operations | k3s manifests, sizing, CI, k6 | TODO | | |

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

## Migration mapping

| This repo | Doc |
| --- | --- |
| V1 tenants and roles | V12, V13 |
| V2 customers | V1, V12, V13 |
| V3 catalog | V2, V12, V13 |

Later migrations are created with `tenant_id` and RLS from the start.

Migration numbers reserved: V4 inventory, V5 media, V6 outbox and consumers, V7 notifications, V8 cart and wishlist,
V9 orders, V10 payments.
