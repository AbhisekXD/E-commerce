# E-commerce Spring Boot App (Modular Monolith)

## Overview

Modules: user, product, cart, order, payment, inventory. Each module has its own package (controller, service, repository, entity, dto). Modules talk through service interfaces and domain events only, so they can later be split into microservices.

Stack: Java 21, Spring Boot 3, Spring Data JPA, PostgreSQL 16, Flyway, Spring Security (JWT), Spring Modulith-style events, Lombok, Validation.

Final design decisions: Spring MVC on virtual threads (not WebFlux), PostgreSQL as the system of record, MongoDB for catalog content, Redis and Elasticsearch as read-side stores, self-hosted k3s on one VPS with HPA autoscaling. Sellable items are product variants: every stock, cart and order reference uses `variant_id`. Payment webhooks follow the “Payment webhook” section, and all cross-store events go through the transactional outbox.

## How to read this document

1. High-level design, low-level design, deployment plan and test plan (this part) give the whole picture.
2. The module sections after them hold the code. Where a module section and a later section differ, the later one is final: product variants, payment webhook checks, transactional outbox with Kafka as the event transport, Keycloak identity (replaces the custom JWT code and `users` table), PostgreSQL only for SQL.

# High-level design

## Components

| Component | Tech | Responsibility | Scales by |
| --- | --- | --- | --- |
| Web | Next.js 15, React 19 | pages, SEO, BFF for auth, proxy to API | HPA 2 to 6 pods, CDN cache |
| API | Spring Boot 3, Java 21 virtual threads | catalog, cart, checkout, payments, admin | HPA 2 to 12 pods |
| Realtime | Spring WebFlux | SSE: live stock, order status, notifications | HPA on memory |
| Identity | Keycloak 26 | login, registration, roles, tokens | 1 pod, 2 with a second node |
| PostgreSQL 16 + PgBouncer | system of record | money, stock, orders, customers, outbox | vertical, then replica |
| MongoDB 7 | catalog content | descriptions, attributes, images | vertical |
| Redis 7 | speed layer | cache, cart, stock gate, Bloom, rate limits, pub/sub | vertical |
| Elasticsearch 8 | search | product search and facets | vertical |
| Traefik + Cloudflare | edge | TLS, load balancing, rate limits, CDN | built in |
| Prometheus, Grafana, Loki | observability | metrics, logs, alerts | built in |

## Request paths

- **Browse:** browser → Cloudflare (cached HTML, assets) → on miss Next.js → Spring API → Redis cache → PostgreSQL / Mongo.
- **Search:** browser → Next.js proxy or direct → Spring API → Elasticsearch.
- **Checkout:** browser → Next.js proxy (adds token) → Spring API → Redis stock gate → PostgreSQL transaction (row locks, order, outbox) → response.
- **Payment:** browser → gateway; gateway → webhook → Spring API → verify HMAC and amount → order PAID → outbox.
- **Events:** outbox relay → Kafka topics → consumer groups → Mongo, Elasticsearch, Redis cache, Bloom, notifications, Redis pub/sub → Realtime → browsers.

## Key quality attributes

| Attribute | How it is met |
| --- | --- |
| Correct stock | sorted `FOR UPDATE` row locks, `CHECK (available >= 0)`, Redis gate in front, concurrency test |
| Exactly-once orders | idempotency key, unique index, idempotent webhooks |
| No lost events | `transactional outbox, Kafka (acks=all, idempotent producer), deduplicating consumers, dead-letter topics` |
| 5,000 concurrent users | CDN + ISR, caches, virtual threads, PgBouncer, bulkheads, HPA, verified by k6 |
| Security | Keycloak OIDC + PKCE, tokens never in browser JS, HMAC webhooks, CSP, rate limits |
| Operability | health probes, graceful shutdown, metrics, logs, alerts, backups, dynamic sizing |

# Low-level design

## Modules and their ports

| Module | Owns tables | Public port (used by others) | Publishes events |
| --- | --- | --- | --- |
| customer | `customers` | `CustomerResolver` | none |
| catalog | `products`, `product_options`, `product_option_values`, `product_variants`, `variant_option_values`, `categories` | `CatalogQueryPort` (variant price and label) | `ProductChangedEvent` |
| inventory | `inventory`, `stock_reservations` | `StockReservationPort`, `StockQueryPort`, `StockGate` | `StockStatusChangedEvent` |
| cart | `cart_items` (+ Redis) | `CartQueryPort` | none |
| order | `orders`, `order_lines` | `OrderQueryPort` | `OrderStatusChangedEvent` |
| payment | `payments`, `processed_webhooks` | none | `PaymentCapturedEvent`, `PaymentFailedEvent` |
| notification | `notifications` | none | `NotificationCreatedEvent` |
| common | `outbox`, `shedlock` | `OutboxPublisher`, utils, errors | none |

Rule: a module reads another module only through its port; ArchUnit fails the build otherwise.

## Order state machine

| From | Allowed to | Triggered by |
| --- | --- | --- |
| PENDING\_PAYMENT | PAID, CANCELLED, EXPIRED | webhook captured / customer cancel or payment failed / reservation expiry job |
| PAID | SHIPPED, REFUNDED | admin |
| SHIPPED | DELIVERED | admin or courier webhook |
| DELIVERED | REFUNDED | admin |
| CANCELLED, EXPIRED, REFUNDED | none | terminal |

Side effects on transition: PAID commits stock reservations; CANCELLED and EXPIRED release them and return Redis gate tokens; every transition writes `OrderStatusChangedEvent` to the outbox.

## Checkout sequence

1. `GatedCheckoutService` reads cart lines (variant ids and quantities).
2. Redis Lua script acquires stock tokens for all lines atomically; sold out → 422 immediately.
3. One PostgreSQL transaction: idempotency check, snapshot variant prices and labels, build `Order`, lock inventory rows in ascending variant id order, reserve, insert reservations, clear cart, write outbox row.
4. Commit. On any failure, Redis tokens are returned.
5. Client starts payment; `Payment` row created before calling the gateway, outside any transaction, with a 10 s timeout and circuit breaker.
6. Webhook: HMAC, insert-if-absent on event id, lock order row, compare amount and currency, move state, commit or release stock, outbox row.

## Design patterns used

| Pattern | Where |
| --- | --- |
| Builder | `Order`, `Product`, `ProductVariant`, `ErrorResponse`, `ApiResponse`, test data builders |
| Strategy + Factory | payment gateways (backend and frontend) |
| State | `OrderStatus` transitions |
| Facade | checkout (`GatedCheckoutService`) |
| Ports and adapters | module ports, `StockGate`, `MembershipFilter`, `TokenVerifier` |
| Outbox + Observer | events to projectors |
| Bulkhead, Circuit breaker | Resilience4j around DB, gateway, search |

## Data model summary

All SQL tables use identity keys, `version` for optimistic locking, `created_at` and `updated_at` as `TIMESTAMPTZ`, and foreign keys with explicit indexes. Money is `NUMERIC(12,2)` in the database, `BigDecimal` in Java, minor units (paise) to gateways. Migrations: V1 customers, V2 catalog with variants, V3 inventory, V4 cart and orders, V5 payments, V6 order history index, V7 outbox, V8 shedlock, V9 notifications, V10 performance indexes. Keycloak uses its own `keycloak` database on the same PostgreSQL server.

# Deployment plan

## Environments

| Environment | Where | Data | Purpose |
| --- | --- | --- | --- |
| local | Docker Compose on your laptop | seed data | development |
| staging | k3s namespace `shop-staging` on the same VPS, small limits | copy of prod catalog, fake payments | final checks, load tests |
| production | k3s namespace `shop` on the 16 GB VPS | real | customers |

## First-time setup (one day)

1. VPS: Ubuntu 24.04, firewall (22, 80, 443), SSH keys only, automatic security updates.
2. Install k3s, cert-manager, Prometheus/Grafana/Loki stack; set `vm.max_map_count`.
3. DNS on Cloudflare: `shop.`, `api.`, `auth.` → VPS IP; proxy on for `shop.` (CDN), TLS full (strict).
4. Create namespace, secrets, run `scripts/size.sh`, apply data stores; wait until healthy.
5. Deploy Keycloak, import realm, create the admin account, test login.
6. Run Flyway Job, deploy API, Realtime, Web; check readiness, HPA, dashboards.
7. Seed catalog through the admin API (or Postman “Admin” folder).
8. Configure backups (Postgres, Mongo, Keycloak DB) and off-site copy with rclone; test one restore.

## Every release (automated)

1. Pull request: build, unit and integration tests, lint, Sonar gate, bundle budget, Postman flow (Newman) against Compose.
2. Merge to `main`: images built and pushed to GHCR, tagged with the commit SHA.
3. Deploy to staging: Flyway Job, then rolling update; Playwright smoke tests and a 5-minute k6 run.
4. Manual approval in GitHub Environments.
5. Deploy to production: Flyway Job (backward-compatible migrations only), rolling update with `maxUnavailable: 0`.
6. Watch error rate and p95 for 15 minutes; automatic rollback (`kubectl rollout undo`) if error rate > 1% or p95 doubles.

Migration rule: expand then contract. Add a column and deploy code that writes both; remove the old one only in a later release. So any release can be rolled back without touching the database.

## Operations

| Concern | Setup |
| --- | --- |
| Alerts | Grafana alerts to Telegram or email: pod restarts, 5xx > 1%, p95 > 800 ms, DB connections > 80%, disk > 80%, payment mismatch, outbox backlog > 1 min, certificate expiry |
| Logs | JSON logs with `traceId`, shipped to Loki, kept 14 days |
| Backups | nightly Postgres and Mongo dumps, 7 days on disk, 30 days off-site; monthly restore drill |
| Scaling up | rerun `size.sh` after a VPS resize; add a second VPS as a k3s node when CPU stays above 70% at peak |
| Disaster recovery | new VPS + k3s + manifests from Git + latest off-site backups; target under 2 hours |

# Test plan

## Levels and gates

| Level | Tools | What it proves | Gate |
| --- | --- | --- | --- |
| Unit (backend) | JUnit 5, AssertJ | domain rules: stock math, state machine, money, variant combos | every PR |
| Unit (frontend) | Vitest | variant matrix, money formatting, error mapping | every PR |
| Component | Testing Library + MSW | UI behaviour: rollback on sold out, form errors, disabled states | every PR |
| Integration | Testcontainers (Postgres, Mongo, Redis, ES, Keycloak) | repositories, locks, outbox, webhooks, security rules | every PR |
| Contract | OpenAPI diff + generated TS types | API changes never silently break the frontend | every PR |
| Architecture | ArchUnit, ESLint boundaries | module rules, no `synchronized`, no field injection | every PR |
| API flow | Postman + Newman | real HTTP flows with Keycloak tokens | every PR |
| End-to-end | Playwright + axe | customer journeys and accessibility | staging deploy |
| Performance | k6 | 5,000 users, p95 targets, no oversell, CDN hit ratio | staging, weekly and before sales |
| Resilience | manual chaos drills | kill DB, Redis, pods during load; orders keep flowing or fail cleanly | monthly |
| Security | OWASP ZAP baseline, Dependabot, Trivy image scan | no known vulnerabilities, headers correct | every release |
| Static analysis | SonarQube | 0 bugs, 0 vulnerabilities, coverage ≥ 80%, duplication < 3% | every PR |

## Must-pass scenarios

1. 200 buyers, 50 units: exactly 50 orders, `available = 0`, no negative stock.
2. Same idempotency key twice in parallel: one order.
3. Webhook with wrong amount: rejected, order stays unpaid, alert fired.
4. Duplicate webhook: one state change.
5. Reservation expires: stock returns, order EXPIRED, Redis gate tokens returned.
6. Redis down: checkout still correct through DB locks (slower), Bloom and gate fail open.
7. Elasticsearch down: search returns a friendly error, rest of the shop works.
8. API pod killed mid-checkout: client retry with the same key returns the order or creates it once.
9. Keycloak down: logged-in users continue until token expiry; public pages unaffected.
10. Variant picker: unavailable combinations disabled, URL reflects the variant, live sold-out greys the chip.
11. Expired session: user is sent to login and returns to the same page.
12. Load: 5,000 users for 10 minutes, p95 browse < 300 ms, checkout < 800 ms, errors < 0.1%.

## Exit criteria for go-live

All gates green on the release commit, all must-pass scenarios green on staging, a successful restore drill, alerts tested once by triggering them, and the k6 report attached to the release.

## Package structure

```
src/main/java/com/shop
├── ShopApplication.java
├── common
│   ├── config         (AsyncConfig, JpaAuditingConfig, ClockConfig, OpenApiConfig)
│   ├── domain         (BaseEntity, Money)
│   ├── exception      (ErrorCode, AppException + subclasses, GlobalExceptionHandler)
│   ├── response       (ApiResponse, PageResponse, ErrorResponse)
│   ├── security       (SecurityConfig, JwtAuthFilter, TokenProvider, JwtTokenProvider, AuthPrincipal)
│   ├── concurrency    (ContextPropagatingDecorator)
│   └── util           (StringUtils, MoneyUtils, PageUtils, SecurityUtils, Preconditions)
├── user
│   ├── api            (AuthController, dto/)
│   ├── application    (AuthService, UserService, events/)
│   ├── domain         (User, Role)
│   └── infrastructure (UserRepository, WelcomeMailListener)
├── product        (same api / application / domain / infrastructure split)
├── inventory      (+ StockReservationPort in application/port)
├── cart
├── order          (+ CheckoutFacade, OrderStatus state machine)
└── payment        (+ gateway/ strategies, PaymentGatewayFactory)

src/main/resources
├── application.yml, application-dev.yml, application-prod.yml
└── db/migration   (V1__users.sql, V2__catalog.sql, V3__inventory.sql, V4__orders.sql, V5__payments.sql)
```

Rule: `api` depends on `application`, `application` on `domain`. `domain` depends on nothing. Modules talk only through `application` ports and events, never another module’s repository.

## application.yml

```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/shop
    username: shop
    hikari:
      maximum-pool-size: 30   # virtual threads are cheap, DB connections are not
    password: ${DB_PASSWORD}
  jpa:
    hibernate.ddl-auto: validate
    open-in-view: false
  flyway:
    enabled: true
jwt:
  secret: ${JWT_SECRET}
  expiry-minutes: 60
```

## common module

```java
// common/domain/BaseEntity.java
@MappedSuperclass @Getter
public abstract class BaseEntity {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
  @CreationTimestamp @Column(updatable = false) private Instant createdAt;
  @UpdateTimestamp private Instant updatedAt;
  @Version private Long version; // optimistic locking on every aggregate
}
```

### Global exception handling

Every error has a stable `ErrorCode` (machine-readable, HTTP status attached). Services throw `AppException` subclasses only. One `@RestControllerAdvice` maps everything, including Spring, validation, security and locking errors, to the same `ErrorResponse` shape with a trace id. Stack traces are logged, never returned.

```java
// common/exception/ErrorCode.java
@Getter @RequiredArgsConstructor
public enum ErrorCode {
  VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Request validation failed"),
  UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Authentication required"),
  FORBIDDEN(HttpStatus.FORBIDDEN, "Access denied"),
  RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "Resource not found"),
  DUPLICATE_RESOURCE(HttpStatus.CONFLICT, "Resource already exists"),
  CONCURRENT_MODIFICATION(HttpStatus.CONFLICT, "Resource was modified, please retry"),
  INSUFFICIENT_STOCK(HttpStatus.UNPROCESSABLE_ENTITY, "Not enough stock"),
  BUSINESS_RULE_VIOLATION(HttpStatus.UNPROCESSABLE_ENTITY, "Business rule violated"),
  PAYMENT_FAILED(HttpStatus.BAD_GATEWAY, "Payment provider error"),
  INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong");

  private final HttpStatus status;
  private final String defaultMessage;
}

// common/exception/AppException.java
@Getter
public abstract class AppException extends RuntimeException {
  private final ErrorCode code;
  private final transient Map<String, Object> details;
  protected AppException(ErrorCode code, String message, Map<String, Object> details) {
    super(message != null ? message : code.getDefaultMessage());
    this.code = code;
    this.details = details == null ? Map.of() : Map.copyOf(details);
  }
}
public class NotFoundException extends AppException {
  public NotFoundException(String entity, Object id) {
    super(ErrorCode.RESOURCE_NOT_FOUND, "%s %s not found".formatted(entity, id), Map.of("entity", entity, "id", id));
  }
}
public class BusinessException extends AppException {
  public BusinessException(String message) { super(ErrorCode.BUSINESS_RULE_VIOLATION, message, null); }
  protected BusinessException(ErrorCode c, String m, Map<String, Object> d) { super(c, m, d); }
}
public class DuplicateResourceException extends AppException {
  public DuplicateResourceException(String field, Object value) {
    super(ErrorCode.DUPLICATE_RESOURCE, "%s already exists".formatted(field), Map.of(field, value));
  }
}
// InsufficientStockException now extends BusinessException with ErrorCode.INSUFFICIENT_STOCK.

// common/response/ErrorResponse.java  (immutable, built with Builder)
@Builder
public record ErrorResponse(Instant timestamp, int status, String code, String message,
                            String path, String traceId, @Singular List<FieldError> fieldErrors,
                            Map<String, Object> details) {
  public record FieldError(String field, String message, Object rejected) {}
}

// common/exception/GlobalExceptionHandler.java
@RestControllerAdvice @Slf4j @RequiredArgsConstructor
public class GlobalExceptionHandler {
  private final Clock clock;

  @ExceptionHandler(AppException.class)
  ResponseEntity<ErrorResponse> app(AppException ex, HttpServletRequest req) {
    log.warn("{} at {}: {}", ex.getCode(), req.getRequestURI(), ex.getMessage());
    return build(ex.getCode(), ex.getMessage(), req, b -> b.details(ex.getDetails()));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ErrorResponse> invalid(MethodArgumentNotValidException ex, HttpServletRequest req) {
    return build(ErrorCode.VALIDATION_FAILED, null, req, b -> ex.getBindingResult().getFieldErrors()
        .forEach(f -> b.fieldError(new ErrorResponse.FieldError(f.getField(), f.getDefaultMessage(), f.getRejectedValue()))));
  }

  @ExceptionHandler({ConstraintViolationException.class, HttpMessageNotReadableException.class,
                     MissingRequestHeaderException.class, MethodArgumentTypeMismatchException.class})
  ResponseEntity<ErrorResponse> badRequest(Exception ex, HttpServletRequest req) {
    return build(ErrorCode.VALIDATION_FAILED, "Malformed request", req, b -> {});
  }

  @ExceptionHandler({OptimisticLockingFailureException.class, PessimisticLockingFailureException.class})
  ResponseEntity<ErrorResponse> locking(Exception ex, HttpServletRequest req) {
    log.info("Lock conflict at {}", req.getRequestURI());
    return build(ErrorCode.CONCURRENT_MODIFICATION, null, req, b -> {});
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<ErrorResponse> integrity(DataIntegrityViolationException ex, HttpServletRequest req) {
    return build(ErrorCode.DUPLICATE_RESOURCE, null, req, b -> {}); // unique / check constraint
  }

  @ExceptionHandler({AuthenticationException.class})
  ResponseEntity<ErrorResponse> auth(Exception ex, HttpServletRequest req) {
    return build(ErrorCode.UNAUTHORIZED, ex.getMessage(), req, b -> {});
  }

  @ExceptionHandler(AccessDeniedException.class)
  ResponseEntity<ErrorResponse> denied(AccessDeniedException ex, HttpServletRequest req) {
    return build(ErrorCode.FORBIDDEN, null, req, b -> {});
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ErrorResponse> unknown(Exception ex, HttpServletRequest req) {
    log.error("Unhandled error at {}", req.getRequestURI(), ex);
    return build(ErrorCode.INTERNAL_ERROR, null, req, b -> {}); // never leak internals
  }

  private ResponseEntity<ErrorResponse> build(ErrorCode code, String message, HttpServletRequest req,
                                              Consumer<ErrorResponse.ErrorResponseBuilder> extra) {
    var b = ErrorResponse.builder()
        .timestamp(clock.instant())
        .status(code.getStatus().value())
        .code(code.name())
        .message(StringUtils.defaultIfBlank(message, code.getDefaultMessage()))
        .path(req.getRequestURI())
        .traceId(MDC.get("traceId"));
    extra.accept(b);
    return ResponseEntity.status(code.getStatus()).body(b.build());
  }
}
```

### Response wrappers

```java
@Builder
public record ApiResponse<T>(boolean success, String message, T data, Instant timestamp) {
  public static <T> ApiResponse<T> ok(T data) {
    return ApiResponse.<T>builder().success(true).message("OK").data(data).timestamp(Instant.now()).build();
  }
}

@Builder
public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages, boolean last) {
  public static <T> PageResponse<T> from(Page<T> p) {
    return PageResponse.<T>builder().items(p.getContent()).page(p.getNumber()).size(p.getSize())
        .totalItems(p.getTotalElements()).totalPages(p.getTotalPages()).last(p.isLast()).build();
  }
}
```

### Utility classes

Final, private constructor, stateless, unit-tested. Only truly cross-cutting helpers live here; domain logic stays in entities.

```java
public final class Preconditions {
  private Preconditions() { throw new AssertionError("utility class"); }
  public static <T> T requireFound(Optional<T> o, String entity, Object id) {
    return o.orElseThrow(() -> new NotFoundException(entity, id));
  }
  public static void check(boolean condition, String message) {
    if (!condition) throw new BusinessException(message);
  }
  public static int requirePositive(int v, String name) {
    if (v <= 0) throw new BusinessException(name + " must be positive");
    return v;
  }
}

public final class MoneyUtils {
  public static final String DEFAULT_CURRENCY = "INR";
  private static final int SCALE = 2;
  private MoneyUtils() { throw new AssertionError("utility class"); }
  public static BigDecimal normalize(BigDecimal v) { return v.setScale(SCALE, RoundingMode.HALF_EVEN); }
  public static BigDecimal multiply(BigDecimal price, int qty) { return normalize(price.multiply(BigDecimal.valueOf(qty))); }
  public static BigDecimal sum(Collection<BigDecimal> values) {
    return normalize(values.stream().reduce(BigDecimal.ZERO, BigDecimal::add));
  }
  public static long toMinorUnits(BigDecimal v) { return normalize(v).movePointRight(SCALE).longValueExact(); } // paise for gateways
}

public final class StringUtils {
  private StringUtils() { throw new AssertionError("utility class"); }
  public static boolean isBlank(String s) { return s == null || s.isBlank(); }
  public static String defaultIfBlank(String s, String fallback) { return isBlank(s) ? fallback : s; }
  public static String normalizeEmail(String e) { return e == null ? null : e.trim().toLowerCase(Locale.ROOT); }
  public static String mask(String s) { return isBlank(s) || s.length() < 4 ? "****" : "****" + s.substring(s.length() - 4); }
}

public final class PageUtils {
  public static final int MAX_PAGE_SIZE = 100;
  private PageUtils() { throw new AssertionError("utility class"); }
  public static Pageable safe(Pageable p) { // stop clients asking for 1,000,000 rows
    return PageRequest.of(Math.max(p.getPageNumber(), 0), Math.min(p.getPageSize(), MAX_PAGE_SIZE), p.getSort());
  }
}

public final class SecurityUtils {
  private SecurityUtils() { throw new AssertionError("utility class"); }
  public static AuthPrincipal currentUser() {
    Authentication a = SecurityContextHolder.getContext().getAuthentication();
    if (a == null || !(a.getPrincipal() instanceof AuthPrincipal p)) throw new AuthenticationCredentialsNotFoundException("Not logged in");
    return p;
  }
}
```

### Builders used across the codebase

- `User.builder()`, `Order.builder()` with `@Singular` lines: aggregates are built valid or not at all (constructor validates).
- `ErrorResponse.builder()`, `ApiResponse.builder()`, `PageResponse.builder()`: immutable response records.
- `Jwts.builder()` for tokens, `PageRequest.of` for paging.
- Test data builders (`aUser().admin().build()`, `anOrder().withLine(p, 2).build()`) in `src/test/.../fixtures`, so tests read like specs.

```java
// src/test/java/com/shop/fixtures/ProductBuilder.java  (hand-written test data builder)
public final class ProductBuilder {
  private String sku = "SKU-" + UUID.randomUUID();
  private String name = "Test product";
  private BigDecimal price = new BigDecimal("499.00");
  private boolean active = true;

  public static ProductBuilder aProduct() { return new ProductBuilder(); }
  public ProductBuilder named(String n) { this.name = n; return this; }
  public ProductBuilder priced(String p) { this.price = new BigDecimal(p); return this; }
  public ProductBuilder inactive() { this.active = false; return this; }

  public Product build() {
    Product p = new Product();
    p.setSku(sku); p.setName(name); p.setPrice(MoneyUtils.normalize(price)); p.setActive(active);
    return p;
  }
}
```

## Virtual threads and async config

Virtual threads handle blocking I/O (JDBC, HTTP to payment gateway) cheaply. Tomcat request threads and @Async both run on virtual threads. Context (MDC trace id, security) is propagated with a TaskDecorator.

```yaml
spring:
  threads:
    virtual:
      enabled: true   # Tomcat + @Async + scheduling use virtual threads
```

```java
@Configuration
@EnableAsync
public class AsyncConfig implements AsyncConfigurer {

  @Bean(name = "appExecutor")
  public AsyncTaskExecutor appExecutor() {
    var exec = new TaskExecutorAdapter(Executors.newVirtualThreadPerTaskExecutor());
    exec.setTaskDecorator(new ContextPropagatingDecorator());
    return exec;
  }

  @Override
  public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
    return (ex, method, params) ->
        LoggerFactory.getLogger(method.getDeclaringClass()).error("Async failure in {}", method.getName(), ex);
  }
}

/** Copies MDC + SecurityContext into the virtual thread. */
public final class ContextPropagatingDecorator implements TaskDecorator {
  @Override
  public Runnable decorate(Runnable task) {
    Map<String, String> mdc = MDC.getCopyOfContextMap();
    SecurityContext sec = SecurityContextHolder.getContext();
    return () -> {
      try {
        if (mdc != null) MDC.setContextMap(mdc);
        SecurityContextHolder.setContext(sec);
        task.run();
      } finally {
        MDC.clear();
        SecurityContextHolder.clearContext();
      }
    };
  }
}
```

Rule of thumb used in this codebase: no `synchronized` blocks around I/O, because they pin the virtual thread to its carrier. Use `ReentrantLock` or database locks instead.

## user module (JWT auth)

SOLID: `TokenProvider` is an interface (DIP), so JWT can be swapped for opaque tokens. `UserService` only manages users (SRP); auth flow lives in `AuthService`.

```java
@Entity @Table(name = "users") @Getter @Setter
@Builder @NoArgsConstructor @AllArgsConstructor
public class User extends BaseEntity {
  @Column(nullable = false, unique = true) private String email;
  @Column(nullable = false) private String passwordHash;
  @Column(nullable = false) private String fullName;
  @Enumerated(EnumType.STRING) @Column(nullable = false) private Role role;
  @Builder.Default private boolean enabled = true;
}

public enum Role { CUSTOMER, ADMIN }

public interface UserRepository extends JpaRepository<User, Long> {
  Optional<User> findByEmailIgnoreCase(String email);
  boolean existsByEmailIgnoreCase(String email);
}

public interface TokenProvider {
  String issue(User user);
  Optional<AuthPrincipal> verify(String token);
}

public record AuthPrincipal(Long userId, String email, Role role) {}

@Component
public class JwtTokenProvider implements TokenProvider {
  private final SecretKey key;
  private final Duration ttl;
  private final Clock clock;

  public JwtTokenProvider(@Value("${jwt.secret}") String secret,
                          @Value("${jwt.expiry-minutes}") long minutes, Clock clock) {
    this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
    this.ttl = Duration.ofMinutes(minutes);
    this.clock = clock;
  }

  @Override
  public String issue(User u) {
    Instant now = clock.instant();
    return Jwts.builder()
        .subject(u.getId().toString())
        .claim("email", u.getEmail())
        .claim("role", u.getRole().name())
        .issuedAt(Date.from(now))
        .expiration(Date.from(now.plus(ttl)))
        .signWith(key)
        .compact();
  }

  @Override
  public Optional<AuthPrincipal> verify(String token) {
    try {
      Claims c = Jwts.parser().verifyWith(key).clock(() -> Date.from(clock.instant()))
          .build().parseSignedClaims(token).getPayload();
      return Optional.of(new AuthPrincipal(Long.valueOf(c.getSubject()),
          c.get("email", String.class), Role.valueOf(c.get("role", String.class))));
    } catch (JwtException | IllegalArgumentException e) {
      return Optional.empty();
    }
  }
}

public record RegisterRequest(@Email @NotBlank String email,
                              @Size(min = 8, max = 72) String password,
                              @NotBlank String fullName) {}
public record LoginRequest(@Email @NotBlank String email, @NotBlank String password) {}
public record TokenResponse(String accessToken, String tokenType) {}

@Service @RequiredArgsConstructor
public class AuthService {
  private final UserRepository users;
  private final PasswordEncoder encoder;
  private final TokenProvider tokens;
  private final ApplicationEventPublisher events;

  @Transactional
  public TokenResponse register(RegisterRequest r) {
    if (users.existsByEmailIgnoreCase(r.email())) throw new DuplicateResourceException("email", r.email());
    User u = users.save(User.builder()
        .email(r.email().toLowerCase(Locale.ROOT))
        .passwordHash(encoder.encode(r.password()))
        .fullName(r.fullName())
        .role(Role.CUSTOMER)
        .build());
    events.publishEvent(new UserRegisteredEvent(u.getId(), u.getEmail())); // welcome mail runs async
    return new TokenResponse(tokens.issue(u), "Bearer");
  }

  @Transactional(readOnly = true)
  public TokenResponse login(LoginRequest r) {
    User u = users.findByEmailIgnoreCase(r.email())
        .filter(User::isEnabled)
        .filter(x -> encoder.matches(r.password(), x.getPasswordHash()))
        .orElseThrow(() -> new BadCredentialsException("Invalid credentials")); // same message: no user enumeration
    return new TokenResponse(tokens.issue(u), "Bearer");
  }
}

public record UserRegisteredEvent(Long userId, String email) {}

@Component @RequiredArgsConstructor
class WelcomeMailListener {
  private final MailSender mail;
  @Async("appExecutor")
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT) // only after user row is committed
  public void on(UserRegisteredEvent e) { mail.sendWelcome(e.email()); }
}
```

### Security filter chain

```java
@Configuration @EnableMethodSecurity @RequiredArgsConstructor
public class SecurityConfig {
  private final TokenProvider tokens;

  @Bean
  SecurityFilterChain chain(HttpSecurity http) throws Exception {
    return http
        .csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(a -> a
            .requestMatchers("/api/auth/**", "/actuator/health").permitAll()
            .requestMatchers(HttpMethod.GET, "/api/products/**").permitAll()
            .anyRequest().authenticated())
        .addFilterBefore(new JwtAuthFilter(tokens), UsernamePasswordAuthenticationFilter.class)
        .build();
  }

  @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }
  @Bean Clock clock() { return Clock.systemUTC(); }
}

@RequiredArgsConstructor
class JwtAuthFilter extends OncePerRequestFilter {
  private final TokenProvider tokens;
  @Override
  protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
      throws ServletException, IOException {
    String h = req.getHeader(HttpHeaders.AUTHORIZATION);
    if (h != null && h.startsWith("Bearer ")) {
      tokens.verify(h.substring(7)).ifPresent(p -> {
        var auth = new UsernamePasswordAuthenticationToken(p, null,
            List.of(new SimpleGrantedAuthority("ROLE_" + p.role().name())));
        SecurityContextHolder.getContext().setAuthentication(auth);
      });
    }
    chain.doFilter(req, res);
  }
}

@RestController @RequestMapping("/api/auth") @RequiredArgsConstructor
class AuthController {
  private final AuthService auth;
  @PostMapping("/register") ApiResponse<TokenResponse> register(@Valid @RequestBody RegisterRequest r) { return ApiResponse.ok(auth.register(r)); }
  @PostMapping("/login") ApiResponse<TokenResponse> login(@Valid @RequestBody LoginRequest r) { return ApiResponse.ok(auth.login(r)); }
}
```

## inventory module (concurrency and locking)

Overselling is the classic e-commerce race. Three layers protect stock:

1. Pessimistic row lock (`SELECT ... FOR UPDATE`) while reserving, with rows always locked in ascending product id order so two orders never deadlock.
2. Optimistic `@Version` on every entity as a second guard for admin edits.
3. A DB check constraint `available >= 0` as the last line of defence.

Reservations expire, so abandoned checkouts release stock automatically.

```sql
-- V3__inventory.sql (PostgreSQL)
CREATE TABLE inventory (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  product_id  BIGINT NOT NULL UNIQUE REFERENCES products(id),
  available   INT    NOT NULL CHECK (available >= 0),
  reserved    INT    NOT NULL DEFAULT 0 CHECK (reserved >= 0),
  version     BIGINT NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE stock_reservations (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  order_id    BIGINT NOT NULL,
  product_id  BIGINT NOT NULL REFERENCES products(id),
  quantity    INT    NOT NULL CHECK (quantity > 0),
  status      VARCHAR(20) NOT NULL CHECK (status IN ('HELD','COMMITTED','RELEASED')),
  expires_at  TIMESTAMPTZ NOT NULL,
  version     BIGINT NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_order_product UNIQUE (order_id, product_id)
);

-- Partial index: the expiry job only ever scans HELD rows.
CREATE INDEX idx_reservation_held_expiry ON stock_reservations (expires_at) WHERE status = 'HELD';
```

PostgreSQL note: `PESSIMISTIC_WRITE` becomes `SELECT ... FOR UPDATE`, and the 3 s lock timeout maps to `SET LOCAL lock_timeout`. A timeout surfaces as `PessimisticLockingFailureException`, which the global handler turns into HTTP 409 “try again”.

```java
@Entity @Table(name = "inventory") @Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Inventory extends BaseEntity {
  @Column(nullable = false, unique = true) private Long productId;
  @Column(nullable = false) private int available;
  @Column(nullable = false) private int reserved;

  // Rich domain model: invariants live in the entity, not in services.
  public void reserve(int qty) {
    if (qty <= 0) throw new IllegalArgumentException("qty must be positive");
    if (available < qty) throw new InsufficientStockException(productId, qty, available);
    available -= qty;
    reserved += qty;
  }

  public void release(int qty) {
    reserved -= qty;
    available += qty;
  }

  public void commit(int qty) { reserved -= qty; } // stock physically leaves
}

public class InsufficientStockException extends BusinessException {
  public InsufficientStockException(Long productId, int wanted, int left) {
    super("Product %d: wanted %d, only %d left".formatted(productId, wanted, left));
  }
}

public interface InventoryRepository extends JpaRepository<Inventory, Long> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
  @Query("select i from Inventory i where i.productId in :ids order by i.productId")
  List<Inventory> lockAllByProductIds(@Param("ids") Collection<Long> ids);
}

public interface ReservationRepository extends JpaRepository<StockReservation, Long> {
  List<StockReservation> findByOrderIdAndStatus(Long orderId, ReservationStatus s);
  @Query("select r.orderId from StockReservation r where r.status = 'HELD' and r.expiresAt < :now")
  List<Long> findExpiredOrderIds(@Param("now") Instant now, Pageable page);
}

/** Port used by other modules (ISP: order module sees only this, never the repository). */
public interface StockReservationPort {
  void reserve(Long orderId, Map<Long, Integer> qtyByProduct);
  void release(Long orderId);
  void commit(Long orderId);
}

@Service @RequiredArgsConstructor @Slf4j
class InventoryService implements StockReservationPort {
  private static final Duration HOLD = Duration.ofMinutes(15);
  private final InventoryRepository inventory;
  private final ReservationRepository reservations;
  private final Clock clock;

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED, timeout = 5)
  public void reserve(Long orderId, Map<Long, Integer> qtyByProduct) {
    // Sorted lock order (query has ORDER BY) prevents deadlocks between concurrent orders.
    List<Inventory> rows = inventory.lockAllByProductIds(new TreeSet<>(qtyByProduct.keySet()));
    if (rows.size() != qtyByProduct.size()) throw new NotFoundException("Inventory for products", qtyByProduct.keySet());

    Instant expiry = clock.instant().plus(HOLD);
    for (Inventory row : rows) {
      int qty = qtyByProduct.get(row.getProductId());
      row.reserve(qty); // throws -> whole tx rolls back, nothing partially held
      reservations.save(StockReservation.held(orderId, row.getProductId(), qty, expiry));
    }
  }

  @Override
  @Transactional
  public void release(Long orderId) { apply(orderId, Inventory::release, ReservationStatus.RELEASED); }

  @Override
  @Transactional
  public void commit(Long orderId) { apply(orderId, Inventory::commit, ReservationStatus.COMMITTED); }

  private void apply(Long orderId, ObjIntConsumer<Inventory> action, ReservationStatus target) {
    List<StockReservation> held = reservations.findByOrderIdAndStatus(orderId, ReservationStatus.HELD);
    if (held.isEmpty()) return; // idempotent: safe to call twice
    Map<Long, StockReservation> byProduct = held.stream()
        .collect(Collectors.toMap(StockReservation::getProductId, Function.identity()));
    for (Inventory row : inventory.lockAllByProductIds(new TreeSet<>(byProduct.keySet()))) {
      StockReservation r = byProduct.get(row.getProductId());
      action.accept(row, r.getQuantity());
      r.moveTo(target);
    }
  }
}

/** Releases abandoned checkouts. ShedLock keeps it to one node in a cluster. */
@Component @RequiredArgsConstructor @Slf4j
class ReservationExpiryJob {
  private final ReservationRepository reservations;
  private final StockReservationPort port;
  private final Clock clock;

  @Scheduled(fixedDelayString = "PT1M")
  @SchedulerLock(name = "reservation-expiry", lockAtMostFor = "PT5M")
  public void releaseExpired() {
    List<Long> orderIds = reservations.findExpiredOrderIds(clock.instant(), PageRequest.of(0, 500));
    orderIds.forEach(id -> {
      try { port.release(id); }
      catch (RuntimeException e) { log.warn("Could not release order {}", id, e); } // retried next run
    });
  }
}
```

Why a DB lock and not `ReentrantLock` here: a JVM lock only protects one instance. Stock must be correct across every pod, so the database row is the lock. `ReentrantLock` is still used for in-process caches.

## cart and order modules

Patterns used here, each for a reason: Builder for the immutable `Order` aggregate, State (enum with allowed transitions) for the order lifecycle, Facade (`CheckoutFacade`) to hide the multi-module checkout flow, and Idempotency key so a double-click never creates two orders.

```java
@Entity @Table(name = "cart_items",
    uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "product_id"}))
@Getter @Setter
public class CartItem extends BaseEntity {
  @Column(nullable = false) private Long userId;
  @Column(nullable = false) private Long productId;
  @Column(nullable = false) private int quantity;
}

public interface CartRepository extends JpaRepository<CartItem, Long> {
  List<CartItem> findByUserId(Long userId);
  Optional<CartItem> findByUserIdAndProductId(Long userId, Long productId);
  void deleteByUserId(Long userId);
}

/** State pattern: each status knows where it may go next. */
public enum OrderStatus {
  PENDING_PAYMENT { Set<OrderStatus> next() { return EnumSet.of(PAID, CANCELLED, EXPIRED); } },
  PAID            { Set<OrderStatus> next() { return EnumSet.of(SHIPPED, REFUNDED); } },
  SHIPPED         { Set<OrderStatus> next() { return EnumSet.of(DELIVERED); } },
  DELIVERED       { Set<OrderStatus> next() { return EnumSet.of(REFUNDED); } },
  CANCELLED, EXPIRED, REFUNDED;

  Set<OrderStatus> next() { return EnumSet.noneOf(OrderStatus.class); }
  public boolean canMoveTo(OrderStatus t) { return next().contains(t); }
}

@Entity @Table(name = "orders") @Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order extends BaseEntity {
  @Column(nullable = false) private Long userId;
  @Column(nullable = false, unique = true) private String idempotencyKey;
  @Enumerated(EnumType.STRING) @Column(nullable = false) private OrderStatus status;
  @Column(nullable = false, precision = 12, scale = 2) private BigDecimal total;
  @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
  private List<OrderLine> lines = new ArrayList<>();

  @Builder
  private Order(Long userId, String idempotencyKey, @Singular List<OrderLine> lines) {
    this.userId = Objects.requireNonNull(userId);
    this.idempotencyKey = Objects.requireNonNull(idempotencyKey);
    this.status = OrderStatus.PENDING_PAYMENT;
    if (lines.isEmpty()) throw new BusinessException("Order needs at least one line");
    lines.forEach(this::addLine);
    this.total = this.lines.stream().map(OrderLine::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  private void addLine(OrderLine l) { l.attachTo(this); lines.add(l); }

  public void moveTo(OrderStatus target) {
    if (!status.canMoveTo(target))
      throw new BusinessException("Illegal transition %s -> %s".formatted(status, target));
    this.status = target;
  }

  public List<OrderLine> getLines() { return Collections.unmodifiableList(lines); }
}

@Entity @Table(name = "order_lines") @Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderLine extends BaseEntity {
  @ManyToOne(fetch = FetchType.LAZY, optional = false) private Order order;
  private Long productId;
  private String productName;   // snapshot: later price/name edits don't change history
  private BigDecimal unitPrice;
  private int quantity;

  public static OrderLine of(Product p, int qty) {
    var l = new OrderLine();
    l.productId = p.getId(); l.productName = p.getName(); l.unitPrice = p.getPrice(); l.quantity = qty;
    return l;
  }
  void attachTo(Order o) { this.order = o; }
  BigDecimal subtotal() { return unitPrice.multiply(BigDecimal.valueOf(quantity)); }
}

public interface OrderRepository extends JpaRepository<Order, Long> {
  Optional<Order> findByIdempotencyKey(String key);
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select o from Order o where o.id = :id")
  Optional<Order> lockById(@Param("id") Long id);
}
```

### Checkout facade

One transaction: read cart, snapshot prices, reserve stock with row locks, save order, clear cart. Payment is not called inside this transaction, so a slow gateway never holds DB locks.

```java
public record OrderPlacedEvent(Long orderId, Long userId, BigDecimal total) {}

@Service @RequiredArgsConstructor @Slf4j
public class CheckoutFacade {
  private final CartRepository carts;
  private final ProductService products;
  private final StockReservationPort stock;
  private final OrderRepository orders;
  private final ApplicationEventPublisher events;

  @Transactional
  public OrderResponse checkout(Long userId, String idempotencyKey) {
    // Idempotency: same key returns the existing order instead of creating a duplicate.
    Optional<Order> existing = orders.findByIdempotencyKey(idempotencyKey);
    if (existing.isPresent()) return OrderResponse.of(existing.get());

    List<CartItem> items = carts.findByUserId(userId);
    if (items.isEmpty()) throw new BusinessException("Cart is empty");

    Order.OrderBuilder builder = Order.builder().userId(userId).idempotencyKey(idempotencyKey);
    Map<Long, Integer> qty = new TreeMap<>();
    for (CartItem ci : items) {
      Product p = products.get(ci.getProductId());
      if (!p.isActive()) throw new BusinessException(p.getName() + " is no longer available");
      builder.line(OrderLine.of(p, ci.getQuantity()));
      qty.merge(p.getId(), ci.getQuantity(), Integer::sum);
    }

    Order order = orders.save(builder.build());
    stock.reserve(order.getId(), qty);       // row locks, sorted, rolls back everything on failure
    carts.deleteByUserId(userId);
    events.publishEvent(new OrderPlacedEvent(order.getId(), userId, order.getTotal()));
    return OrderResponse.of(order);
  }
}

@RestController @RequestMapping("/api/orders") @RequiredArgsConstructor
class OrderController {
  private final CheckoutFacade checkout;

  @PostMapping("/checkout")
  ResponseEntity<ApiResponse<OrderResponse>> checkout(@AuthenticationPrincipal AuthPrincipal me,
                                                      @RequestHeader("Idempotency-Key") @NotBlank String key) {
    return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(checkout.checkout(me.userId(), key)));
  }
}
```

A unique index on `idempotency_key` also catches the rare case where two identical requests pass the lookup at the same instant: the second insert fails and the client retries, getting the first order back.

## payment module

Strategy: each gateway (Razorpay, Stripe, COD) implements `PaymentGateway`. Factory: `PaymentGatewayFactory` picks one by method, and new gateways plug in with no change to existing code (Open/Closed). Gateway calls run on virtual threads with a timeout, outside any DB transaction. Webhooks are verified, idempotent, and lock the order row before changing status.

```java
public enum PaymentMethod { RAZORPAY, STRIPE, COD }

public record PaymentIntent(String gatewayRef, String clientSecret) {}
public record GatewayEvent(String gatewayRef, Long orderId, boolean success, String eventId) {}

/** Strategy */
public interface PaymentGateway {
  PaymentMethod method();
  PaymentIntent createIntent(Long orderId, BigDecimal amount, String currency);
  GatewayEvent parseAndVerify(String payload, String signature); // throws on bad signature
}

@Component
class CashOnDeliveryGateway implements PaymentGateway {
  public PaymentMethod method() { return PaymentMethod.COD; }
  public PaymentIntent createIntent(Long orderId, BigDecimal amount, String c) {
    return new PaymentIntent("COD-" + orderId, null);
  }
  public GatewayEvent parseAndVerify(String p, String s) { throw new UnsupportedOperationException("COD has no webhook"); }
}

/** Factory: Spring injects every strategy; adding a gateway = adding one @Component. */
@Component
class PaymentGatewayFactory {
  private final Map<PaymentMethod, PaymentGateway> byMethod;
  PaymentGatewayFactory(List<PaymentGateway> gateways) {
    this.byMethod = gateways.stream()
        .collect(Collectors.toUnmodifiableMap(PaymentGateway::method, Function.identity()));
  }
  PaymentGateway of(PaymentMethod m) {
    return Optional.ofNullable(byMethod.get(m))
        .orElseThrow(() -> new BusinessException("Payment method not supported: " + m));
  }
}

@Entity @Table(name = "processed_webhooks") @Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) @AllArgsConstructor
class ProcessedWebhook {
  @Id private String eventId;   // primary key = natural idempotency guard
  private Instant processedAt;
}
interface ProcessedWebhookRepository extends JpaRepository<ProcessedWebhook, String> {}

@Service @RequiredArgsConstructor @Slf4j
public class PaymentService {
  private static final Duration GATEWAY_TIMEOUT = Duration.ofSeconds(10);
  private final PaymentGatewayFactory factory;
  private final OrderRepository orders;
  private final StockReservationPort stock;
  private final ProcessedWebhookRepository webhooks;
  private final AsyncTaskExecutor appExecutor;
  private final Clock clock;

  /** No @Transactional: network call must never hold a DB connection or lock. */
  public PaymentIntent startPayment(Long userId, Long orderId, PaymentMethod method) {
    Order order = orders.findById(orderId)
        .filter(o -> o.getUserId().equals(userId))
        .orElseThrow(() -> new NotFoundException("Order", orderId));
    if (order.getStatus() != OrderStatus.PENDING_PAYMENT) throw new BusinessException("Order is not payable");

    PaymentGateway gw = factory.of(method);
    CompletableFuture<PaymentIntent> call = CompletableFuture.supplyAsync(
        () -> gw.createIntent(orderId, order.getTotal(), "INR"), appExecutor);
    try {
      return call.get(GATEWAY_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      call.cancel(true);
      throw new BusinessException("Payment gateway timed out, please retry");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    } catch (ExecutionException e) {
      throw new BusinessException("Payment gateway error: " + e.getCause().getMessage());
    }
  }

  /** Webhook: verified, idempotent, order row locked. */
  @Transactional
  public void onWebhook(PaymentMethod method, String payload, String signature) {
    GatewayEvent ev = factory.of(method).parseAndVerify(payload, signature);
    if (webhooks.existsById(ev.eventId())) { log.info("Duplicate webhook {}", ev.eventId()); return; }
    webhooks.save(new ProcessedWebhook(ev.eventId(), clock.instant()));

    Order order = orders.lockById(ev.orderId()).orElseThrow(() -> new NotFoundException("Order", ev.orderId()));
    if (order.getStatus() != OrderStatus.PENDING_PAYMENT) return; // late webhook after expiry/cancel
    if (ev.success()) {
      order.moveTo(OrderStatus.PAID);
      stock.commit(order.getId());
    } else {
      order.moveTo(OrderStatus.CANCELLED);
      stock.release(order.getId());
    }
  }
}
```

The webhook handler above shows the first version. The final handler, with amount, currency and gateway-reference checks, is in the “Payment webhook” section further down.

## Bloom filters

A Bloom filter answers “definitely not present” or “maybe present” in O(1) with a few MB of memory. It never gives a false negative, so a “no” lets us skip the database. A “maybe” still goes to the database, and the unique constraints there stay the source of truth.

Two uses:

1. **Email availability** on register and the live “is this email taken?” check: most new emails are free, so the filter says “no” and we skip the query.
2. **Cache-penetration guard** on `GET /api/products/{id}`: bots hitting random ids are rejected with 404 before Redis or PostgreSQL.

The filter lives in Redis (Redisson `RBloomFilter`), not in the JVM. An in-memory Guava filter per pod would miss items added by other pods, which breaks the no-false-negative guarantee. Items are added only after the transaction commits.

```xml
<dependency><groupId>org.redisson</groupId><artifactId>redisson-spring-boot-starter</artifactId><version>3.37.0</version></dependency>
```

```yaml
app:
  bloom:
    users-email:  { expected-insertions: 5000000, false-positive-rate: 0.001 }
    products-id:  { expected-insertions: 1000000, false-positive-rate: 0.001 }
```

```java
// common/bloom/BloomProperties.java
@ConfigurationProperties(prefix = "app.bloom")
public record BloomProperties(Spec usersEmail, Spec productsId) {
  public record Spec(long expectedInsertions, double falsePositiveRate) {}
}

/** Port, so domain code never depends on Redisson (DIP). */
public interface MembershipFilter<T> {
  boolean mightContain(T value);
  void add(T value);
  void addAll(Collection<T> values);
}

// common/bloom/RedisBloomFilter.java
@RequiredArgsConstructor
public class RedisBloomFilter<T> implements MembershipFilter<T> {
  private final RBloomFilter<T> delegate;
  private final MeterRegistry meters;
  private final String name;

  @Override
  public boolean mightContain(T value) {
    try {
      boolean hit = delegate.contains(value);
      meters.counter("bloom.check", "filter", name, "result", hit ? "maybe" : "no").increment();
      return hit;
    } catch (RedisException e) {
      // Fail open: if Redis is down, behave as "maybe" and let the DB decide. Never block users.
      meters.counter("bloom.error", "filter", name).increment();
      return true;
    }
  }
  @Override public void add(T value) { delegate.add(value); }
  @Override public void addAll(Collection<T> values) { delegate.add(values); }
}

// common/bloom/BloomConfig.java
@Configuration @EnableConfigurationProperties(BloomProperties.class)
class BloomConfig {
  @Bean MembershipFilter<String> emailFilter(RedissonClient r, BloomProperties p, MeterRegistry m) {
    return create(r, "bloom:users:email", p.usersEmail(), m);
  }
  @Bean MembershipFilter<Long> productIdFilter(RedissonClient r, BloomProperties p, MeterRegistry m) {
    return create(r, "bloom:products:id", p.productsId(), m);
  }
  private <T> MembershipFilter<T> create(RedissonClient r, String key, BloomProperties.Spec s, MeterRegistry m) {
    RBloomFilter<T> f = r.getBloomFilter(key);
    f.tryInit(s.expectedInsertions(), s.falsePositiveRate()); // no-op if already created by another pod
    return new RedisBloomFilter<>(f, m, key);
  }
}
```

### Warm-up on startup

Streams ids and emails in pages, so a fresh Redis is filled without loading every row into memory. A distributed lock makes sure only one pod does it.

```java
@Component @RequiredArgsConstructor @Slf4j
class BloomWarmUp {
  private static final int PAGE = 5_000;
  private final UserRepository users;
  private final ProductRepository products;
  private final MembershipFilter<String> emailFilter;
  private final MembershipFilter<Long> productIdFilter;
  private final RedissonClient redisson;

  @EventListener(ApplicationReadyEvent.class)
  @Async("appExecutor") // runs on a virtual thread, startup is not delayed
  public void warmUp() {
    RLock lock = redisson.getLock("lock:bloom-warmup");
    if (!tryLock(lock)) { log.info("Another instance is warming Bloom filters"); return; }
    try {
      PageUtils.forEachPage(p -> users.findAllEmails(p), PAGE, emailFilter::addAll);
      PageUtils.forEachPage(p -> products.findAllIds(p), PAGE, productIdFilter::addAll);
      log.info("Bloom filters warmed");
    } finally {
      if (lock.isHeldByCurrentThread()) lock.unlock();
    }
  }

  private static boolean tryLock(RLock lock) {
    try { return lock.tryLock(0, 10, TimeUnit.MINUTES); }
    catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
  }
}

// added to PageUtils
public static <T> void forEachPage(Function<Pageable, Slice<T>> fetch, int size, Consumer<List<T>> sink) {
  Pageable page = PageRequest.of(0, size);
  Slice<T> slice;
  do {
    slice = fetch.apply(page);
    if (slice.hasContent()) sink.accept(slice.getContent());
    page = slice.nextPageable();
  } while (slice.hasNext());
}

// repository additions (Slice avoids an extra COUNT query)
@Query("select u.email from User u") Slice<String> findAllEmails(Pageable p);   // UserRepository
@Query("select p.id from Product p") Slice<Long> findAllIds(Pageable p);       // ProductRepository
```

### Using it

```java
// AuthService.register
String email = StringUtils.normalizeEmail(r.email());
if (emailFilter.mightContain(email) && users.existsByEmailIgnoreCase(email)) {
  throw new DuplicateResourceException("email", email);   // DB confirms the "maybe"
}
// ...save user, then after commit:

@Component @RequiredArgsConstructor
class EmailFilterUpdater {
  private final MembershipFilter<String> emailFilter;
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  void on(UserRegisteredEvent e) { emailFilter.add(e.email()); }
}

// ProductService.get
@Transactional(readOnly = true)
public Product get(Long id) {
  if (!productIdFilter.mightContain(id)) throw new NotFoundException("Product", id); // no DB hit
  return repo.findById(id).orElseThrow(() -> new NotFoundException("Product", id));
}
// ProductService.create publishes ProductCreatedEvent; an AFTER_COMMIT listener adds the id.
```

Limits to know: a Bloom filter cannot delete. A deleted product stays “maybe” and simply falls through to the DB, which is harmless. If the false-positive rate climbs past capacity, rebuild into a new key and swap it in.

## Flash-sale stock gate (Redis + Lua)

Problem: in a flash sale thousands of checkouts want the same inventory row lock, so requests queue, the Hikari pool drains, and the whole site slows down because of one product.

Fix: an atomic Redis counter in front of PostgreSQL. A Lua script checks and decrements stock for all lines of an order in one step, so Redis never oversells and never leaves half an order held. Only requests that pass the gate reach the database row lock, which then sees normal traffic. PostgreSQL stays the source of truth; Redis is a gate, not the ledger.

Flow:

1. `RedisStockGate.tryAcquire(orderKey, qtyByProduct)` runs the Lua script. “Sold out” returns 422 immediately, with no DB connection used.
2. Pass → `CheckoutFacade` runs the existing transaction with the sorted `FOR UPDATE` reservation.
3. If the DB transaction fails or rolls back, the gate tokens are returned (compensation).
4. Release, expiry and cancel also return tokens, via AFTER\_COMMIT listeners.
5. A reconciliation job resyncs Redis from PostgreSQL every few minutes, so drift can never grow.

```lua
-- resources/redis/acquire_stock.lua
-- KEYS = stock keys (stock:{productId}), ARGV = quantities, last ARGV = order key
local orderKey = ARGV[#ARGV]
if redis.call('EXISTS', orderKey) == 1 then return 1 end   -- idempotent retry
for i, key in ipairs(KEYS) do
  local left = tonumber(redis.call('GET', key) or '-1')
  if left < 0 then return -1 end                       -- not loaded: fall back to DB path
  if left < tonumber(ARGV[i]) then return 0 end        -- sold out, nothing taken
end
for i, key in ipairs(KEYS) do
  redis.call('DECRBY', key, ARGV[i])
end
redis.call('SET', orderKey, cjson.encode({keys = KEYS, qty = ARGV}), 'EX', 1800)
return 1
```

```lua
-- resources/redis/release_stock.lua   KEYS[1] = order key
local raw = redis.call('GET', KEYS[1])
if not raw then return 0 end                            -- already released: idempotent
local o = cjson.decode(raw)
for i, key in ipairs(o.keys) do redis.call('INCRBY', key, o.qty[i]) end
redis.call('DEL', KEYS[1])
return 1
```

```java
// inventory/application/port/StockGate.java
public interface StockGate {
  enum Result { ACQUIRED, SOLD_OUT, UNAVAILABLE }
  Result tryAcquire(String gateKey, Map<Long, Integer> qtyByProduct);
  void release(String gateKey);
}

// inventory/infrastructure/RedisStockGate.java
@Component @RequiredArgsConstructor @Slf4j
class RedisStockGate implements StockGate {
  private final StringRedisTemplate redis;
  private final RedisScript<Long> acquireScript;   // loaded once from acquire_stock.lua (EVALSHA)
  private final RedisScript<Long> releaseScript;

  @Override
  public Result tryAcquire(String gateKey, Map<Long, Integer> qtyByProduct) {
    var sorted = new TreeMap<>(qtyByProduct);
    List<String> keys = sorted.keySet().stream().map(RedisStockGate::stockKey).toList();
    List<String> args = new ArrayList<>(sorted.values().stream().map(String::valueOf).toList());
    args.add(orderKey(gateKey));
    try {
      Long r = redis.execute(acquireScript, keys, args.toArray());
      return switch (r == null ? -1 : r.intValue()) {
        case 1 -> Result.ACQUIRED;
        case 0 -> Result.SOLD_OUT;
        default -> Result.UNAVAILABLE;
      };
    } catch (DataAccessException e) {
      log.warn("Stock gate unavailable, falling back to DB locking", e);
      return Result.UNAVAILABLE;   // fail open: DB row lock still guarantees correctness
    }
  }

  @Override
  public void release(String gateKey) {
    try { redis.execute(releaseScript, List.of(orderKey(gateKey))); }
    catch (DataAccessException e) { log.warn("Gate release failed for {}, reconciler will fix", gateKey, e); }
  }

  static String stockKey(Long productId) { return "stock:{" + productId + "}"; }
  static String orderKey(String gateKey) { return "stock:order:" + gateKey; }
}
```

```java
// CheckoutFacade: gate before the transaction, compensate on failure
@Service @RequiredArgsConstructor
public class GatedCheckoutService {
  private final StockGate gate;
  private final CheckoutFacade checkout;     // existing @Transactional checkout
  private final CartRepository carts;

  public OrderResponse checkout(Long userId, String idempotencyKey) {
    Map<Long, Integer> qty = carts.findByUserId(userId).stream()
        .collect(Collectors.toMap(CartItem::getProductId, CartItem::getQuantity, Integer::sum, TreeMap::new));
    Preconditions.check(!qty.isEmpty(), "Cart is empty");

    StockGate.Result r = gate.tryAcquire(idempotencyKey, qty);
    if (r == StockGate.Result.SOLD_OUT) throw new InsufficientStockException(qty.keySet());

    try {
      return checkout.checkout(userId, idempotencyKey);   // DB lock + reservation, the real ledger
    } catch (RuntimeException e) {
      if (r == StockGate.Result.ACQUIRED) gate.release(idempotencyKey); // give tokens back
      throw e;
    }
  }
}
// Order cancel / expiry / payment failure listeners call gate.release(order.getIdempotencyKey()) AFTER_COMMIT.
```

```java
// Reconciler: PostgreSQL is truth, Redis follows it
@Component @RequiredArgsConstructor
class StockGateReconciler {
  private final InventoryRepository inventory;
  private final StringRedisTemplate redis;

  @Scheduled(fixedDelayString = "PT5M")
  @SchedulerLock(name = "stock-gate-reconcile", lockAtMostFor = "PT4M")
  void reconcile() {
    PageUtils.forEachPage(inventory::findAvailability, 1_000, rows ->
        redis.executePipelined((RedisCallback<Object>) c -> {
          rows.forEach(row -> c.stringCommands().set(
              RedisStockGate.stockKey(row.productId()).getBytes(StandardCharsets.UTF_8),
              String.valueOf(row.available()).getBytes(StandardCharsets.UTF_8)));
          return null;
        }));
  }
}
// InventoryRepository: @Query("select new com.shop.inventory.domain.Availability(i.productId, i.available) from Inventory i")
//                      Slice<Availability> findAvailability(Pageable p);
```

Trade-offs: the reconciler can briefly overwrite a decrement that is in flight, so for a few seconds Redis may allow a little more than is left. That is safe, because the DB row lock rejects the extra orders. It only costs some wasted DB work. Keys use `{productId}` hash tags, so a multi-product script works on Redis Cluster only when the products share a slot; for cluster mode, gate per product and compensate, or run the gate on a dedicated non-cluster Redis.

## Polyglot persistence

One SQL store and one NoSQL store, each owning the data it is best at. PostgreSQL holds money, stock and order history; MongoDB holds the flexible product catalog. Redis and Elasticsearch are supporting read-side stores fed by events.

| Store | Owns | Why |
| --- | --- | --- |
| PostgreSQL | users, inventory, reservations, orders and order history, payments, outbox | ACID, row locks, constraints, JSONB when needed |
| MongoDB | product catalog (attributes, variants, media) | flexible schema per category |
| Redis | cache, cart, stock gate, Bloom filters, rate limits | in-memory speed, atomic Lua |
| Elasticsearch | product search index | full text, typo tolerance, facets |

Order history stays in PostgreSQL: a composite index serves “my last 20 orders” in milliseconds, and it can be range-partitioned by month if the table grows large.

```sql
-- V6__order_history_index.sql
CREATE INDEX idx_orders_user_created ON orders (user_id, created_at DESC, id DESC);
```

```java
// OrderRepository: keyset pagination, no OFFSET scans on deep pages
@Query("""
  select o from Order o
  where o.userId = :userId and (o.createdAt < :before or (o.createdAt = :before and o.id < :beforeId))
  order by o.createdAt desc, o.id desc""")
List<Order> history(Long userId, Instant before, Long beforeId, Limit limit);
```

Data flow: a write goes to its owner, an outbox row is written in the same transaction, a relay publishes it, and listeners update Mongo, Elasticsearch and Redis. A failed projection is retried from the outbox, never lost.

### Multiple stores in one Spring Boot app

Each store gets its own repository package so Spring never confuses them.

```java
@Configuration
@EnableJpaRepositories(basePackages = "com.shop.**.infrastructure.jpa")
@EnableMongoRepositories(basePackages = "com.shop.**.infrastructure.mongo")
@EnableElasticsearchRepositories(basePackages = "com.shop.**.infrastructure.search")
class PersistenceConfig {}
```

```yaml
spring:
  data:
    mongodb: { uri: mongodb://localhost:27017/catalog }
    redis: { host: localhost, port: 6379 }
  elasticsearch:
    uris: http://localhost:9200
```

### MongoDB: product catalog

```java
@Document("products") @Builder @Getter
@CompoundIndex(name = "cat_active", def = "{'categoryId': 1, 'active': 1}")
public class CatalogProduct {
  @Id private String id;               // same value as SQL product id, as string
  @Indexed(unique = true) private String sku;
  private String name;
  private String categoryId;
  private BigDecimal price;
  private Map<String, Object> attributes;   // RAM, size, fabric... differs per category
  @Singular private List<Variant> variants;
  @Singular private List<String> images;
  private boolean active;
  @Version private Long version;
  public record Variant(String sku, Map<String, String> options, BigDecimal price) {}
}

interface CatalogProductRepository extends MongoRepository<CatalogProduct, String> {
  Page<CatalogProduct> findByCategoryIdAndActiveTrue(String categoryId, Pageable p);
}
```

### Elasticsearch: product search

```java
@Document(indexName = "products") @Setting(settingPath = "es/products-settings.json") @Builder @Getter
public class ProductSearchDoc {
  @Id private String id;
  @MultiField(mainField = @Field(type = FieldType.Text, analyzer = "standard"),
              otherFields = @InnerField(suffix = "suggest", type = FieldType.Search_As_You_Type))
  private String name;
  @Field(type = FieldType.Keyword) private String categoryId;
  @Field(type = FieldType.Scaled_Float, scalingFactor = 100) private BigDecimal price;
  @Field(type = FieldType.Boolean) private boolean active;
}

@Service @RequiredArgsConstructor
class ProductSearchService {
  private final ElasticsearchOperations es;
  public SearchHits<ProductSearchDoc> search(String q, String category, Pageable p) {
    var query = NativeQuery.builder()
        .withQuery(b -> b.bool(bool -> {
          bool.must(m -> m.multiMatch(mm -> mm.query(q).fields("name^3", "name.suggest").fuzziness("AUTO")));
          bool.filter(f -> f.term(t -> t.field("active").value(true)));
          if (category != null) bool.filter(f -> f.term(t -> t.field("categoryId").value(category)));
          return bool;
        }))
        .withPageable(PageUtils.safe(p))
        .build();
    return es.search(query, ProductSearchDoc.class);
  }
}
```

### Projections: one event, many stores

Each projector is independent (SRP), idempotent (upserts keyed by id + version), and runs async on virtual threads after commit. A failure in Elasticsearch never affects Mongo or the order itself.

```java
public interface Projector<E> { void project(E event); }

@Component @RequiredArgsConstructor
class ProductProjectors {
  private final CatalogProductRepository mongo;
  private final ElasticsearchOperations es;
  private final MembershipFilter<Long> productIdFilter;
  private final CacheManager cache;

  @Async("appExecutor") @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  @Retryable(maxAttempts = 5, backoff = @Backoff(delay = 200, multiplier = 2))
  public void toMongo(ProductChangedEvent e) { mongo.save(CatalogMapper.toDocument(e)); }

  @Async("appExecutor") @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  @Retryable(maxAttempts = 5, backoff = @Backoff(delay = 200, multiplier = 2))
  public void toSearch(ProductChangedEvent e) { es.save(SearchMapper.toDoc(e)); }

  @Async("appExecutor") @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void toCacheAndBloom(ProductChangedEvent e) {
    productIdFilter.add(e.productId());
    Optional.ofNullable(cache.getCache("products")).ifPresent(c -> c.evict(e.productId()));
  }
}
```

In-process events are fine while this is one app. For guaranteed delivery after a crash, the outbox table plus Kafka replaces `@TransactionalEventListener` as the transport; projectors stay the same.

## Deployment: self-hosted k3s on your own VPS (free)

Everything runs on one VPS with k3s, a lightweight, free Kubernetes. k3s already includes Traefik (ingress and load balancer), metrics-server (needed for autoscaling) and a local-path storage class, so no paid service is needed. The app autoscales with HPA; data stores run as single-replica StatefulSets with nightly backups.

Minimum VPS: 4 vCPU, 8 GB RAM, 80 GB SSD. Autoscaling can only use what this machine has; when it runs out, add a second VPS as a k3s agent node and pods spread across both.

| Component | Runs as | Memory limit |
| --- | --- | --- |
| k3s + Traefik | system | \~600 MB |
| Spring app | Deployment + HPA, 2 to 6 pods | 768 MB each |
| PostgreSQL 16 | StatefulSet, 1 replica | 1.5 GB |
| MongoDB 7 | StatefulSet, 1 replica | 1 GB |
| Redis 7 | StatefulSet, AOF persistence | 512 MB |
| Elasticsearch 8 | StatefulSet, single node, 1 GB heap | 2 GB |
| Backups | CronJobs to a second disk or free object storage | small |

### 1. Install k3s

```bash
# On the VPS (Ubuntu 22.04/24.04)
curl -sfL https://get.k3s.io | sh -s - --write-kubeconfig-mode 644
kubectl get nodes                     # Ready
kubectl top nodes                     # metrics-server works -> HPA will work

# Elasticsearch needs this kernel setting
echo 'vm.max_map_count=262144' | sudo tee /etc/sysctl.d/99-es.conf && sudo sysctl --system

# Firewall: only SSH, HTTP, HTTPS from outside
sudo ufw allow 22,80,443/tcp && sudo ufw enable

# Later, to add a second VPS:  curl -sfL https://get.k3s.io | K3S_URL=https://<vps1>:6443 K3S_TOKEN=<token> sh -
```

### 2. Namespace and secrets

```bash
kubectl create namespace shop
kubectl -n shop create secret generic shop-secrets \
  --from-literal=DB_PASSWORD='change-me' \
  --from-literal=JWT_SECRET="$(openssl rand -base64 48)" \
  --from-literal=MONGO_PASSWORD='change-me' \
  --from-literal=REDIS_PASSWORD='change-me' \
  --from-literal=ELASTIC_PASSWORD='change-me'
```

### 3. Data stores

```yaml
# postgres.yaml
apiVersion: apps/v1
kind: StatefulSet
metadata: { name: postgres, namespace: shop }
spec:
  serviceName: postgres
  replicas: 1
  selector: { matchLabels: { app: postgres } }
  template:
    metadata: { labels: { app: postgres } }
    spec:
      containers:
        - name: postgres
          image: postgres:16-alpine
          env:
            - { name: POSTGRES_DB, value: shop }
            - { name: POSTGRES_USER, value: shop }
            - { name: POSTGRES_PASSWORD, valueFrom: { secretKeyRef: { name: shop-secrets, key: DB_PASSWORD } } }
            - { name: PGDATA, value: /var/lib/postgresql/data/pgdata }
          args: ["-c", "max_connections=200", "-c", "shared_buffers=384MB"]
          ports: [{ containerPort: 5432 }]
          resources: { requests: { memory: 1Gi, cpu: 250m }, limits: { memory: 1536Mi } }
          readinessProbe: { exec: { command: ["pg_isready", "-U", "shop"] }, periodSeconds: 5 }
          volumeMounts: [{ name: data, mountPath: /var/lib/postgresql/data }]
  volumeClaimTemplates:
    - metadata: { name: data }
      spec: { accessModes: [ReadWriteOnce], storageClassName: local-path, resources: { requests: { storage: 20Gi } } }
---
apiVersion: v1
kind: Service
metadata: { name: postgres, namespace: shop }
spec: { clusterIP: None, selector: { app: postgres }, ports: [{ port: 5432 }] }
```

MongoDB, Redis and Elasticsearch follow the same StatefulSet + headless Service shape. The parts that differ:

```yaml
# mongo container
image: mongo:7
env:
  - { name: MONGO_INITDB_ROOT_USERNAME, value: shop }
  - { name: MONGO_INITDB_ROOT_PASSWORD, valueFrom: { secretKeyRef: { name: shop-secrets, key: MONGO_PASSWORD } } }
args: ["--wiredTigerCacheSizeGB", "0.5"]
resources: { limits: { memory: 1Gi } }
# mount /data/db, 10Gi

# redis container
image: redis:7-alpine
command: ["sh", "-c", "redis-server --appendonly yes --maxmemory 400mb --maxmemory-policy noeviction --requirepass $REDIS_PASSWORD"]
resources: { limits: { memory: 512Mi } }
# noeviction: stock gate and Bloom keys must never be evicted. Cache uses TTLs instead.
# mount /data, 2Gi

# elasticsearch container
image: docker.elastic.co/elasticsearch/elasticsearch:8.15.0
env:
  - { name: discovery.type, value: single-node }
  - { name: ES_JAVA_OPTS, value: "-Xms1g -Xmx1g" }
  - { name: xpack.security.enabled, value: "true" }
  - { name: ELASTIC_PASSWORD, valueFrom: { secretKeyRef: { name: shop-secrets, key: ELASTIC_PASSWORD } } }
resources: { limits: { memory: 2Gi } }
# mount /usr/share/elasticsearch/data, 10Gi
```

### 4. The app: Deployment, Service, autoscaling

```yaml
apiVersion: apps/v1
kind: Deployment
metadata: { name: shop-api, namespace: shop }
spec:
  replicas: 2
  strategy: { type: RollingUpdate, rollingUpdate: { maxSurge: 1, maxUnavailable: 0 } }
  selector: { matchLabels: { app: shop-api } }
  template:
    metadata: { labels: { app: shop-api } }
    spec:
      terminationGracePeriodSeconds: 40
      containers:
        - name: api
          image: ghcr.io/<your-user>/shop-api:1.0.0     # free GitHub Container Registry
          env:
            - { name: SPRING_PROFILES_ACTIVE, value: k3s }
            - { name: JAVA_TOOL_OPTIONS, value: "-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -XX:TieredStopAtLevel=1" }
          envFrom: [{ secretRef: { name: shop-secrets } }]
          ports: [{ containerPort: 8080 }]
          resources:
            requests: { cpu: 250m, memory: 768Mi }   # HPA measures CPU against this request
            limits: { memory: 768Mi }
          startupProbe:   { httpGet: { path: /actuator/health/liveness, port: 8080 }, failureThreshold: 60, periodSeconds: 2 }
          livenessProbe:  { httpGet: { path: /actuator/health/liveness, port: 8080 }, periodSeconds: 10 }
          readinessProbe: { httpGet: { path: /actuator/health/readiness, port: 8080 }, periodSeconds: 5 }
          lifecycle: { preStop: { sleep: { seconds: 5 } } }
---
apiVersion: v1
kind: Service
metadata: { name: shop-api, namespace: shop }
spec: { selector: { app: shop-api }, ports: [{ port: 80, targetPort: 8080 }] }
---
apiVersion: autoscaling/v2
kind: HorizontalPodAutoscaler
metadata: { name: shop-api, namespace: shop }
spec:
  scaleTargetRef: { apiVersion: apps/v1, kind: Deployment, name: shop-api }
  minReplicas: 2
  maxReplicas: 6          # what 8 GB can hold next to the databases
  metrics:
    - type: Resource
      resource: { name: cpu, target: { type: Utilization, averageUtilization: 70 } }
    - type: Resource
      resource: { name: memory, target: { type: Utilization, averageUtilization: 85 } }
  behavior:
    scaleUp:   { stabilizationWindowSeconds: 0,   policies: [{ type: Pods, value: 2, periodSeconds: 30 }] }
    scaleDown: { stabilizationWindowSeconds: 300, policies: [{ type: Pods, value: 1, periodSeconds: 60 }] }
```

```yaml
# application-k3s.yml
server:
  shutdown: graceful
  forward-headers-strategy: framework     # client IP and https from Traefik
spring:
  datasource:
    url: jdbc:postgresql://postgres.shop.svc.cluster.local:5432/shop
    username: shop
    hikari.maximum-pool-size: 25          # 6 pods x 25 = 150 < max_connections 200
  data:
    mongodb.uri: mongodb://shop:${MONGO_PASSWORD}@mongo.shop.svc.cluster.local:27017/catalog?authSource=admin
    redis: { host: redis.shop.svc.cluster.local, port: 6379, password: ${REDIS_PASSWORD} }
  elasticsearch:
    uris: https://elasticsearch.shop.svc.cluster.local:9200
    username: elastic
    password: ${ELASTIC_PASSWORD}
management:
  endpoint.health.probes.enabled: true
  endpoints.web.exposure.include: health,prometheus
```

### 5. Load balancer and free HTTPS (Traefik + Let’s Encrypt)

Traefik spreads requests across all ready pods and drops a pod the moment its readiness probe fails. cert-manager gets free certificates.

```bash
kubectl apply -f https://github.com/cert-manager/cert-manager/releases/download/v1.15.3/cert-manager.yaml
```

```yaml
apiVersion: cert-manager.io/v1
kind: ClusterIssuer
metadata: { name: letsencrypt }
spec:
  acme:
    server: https://acme-v02.api.letsencrypt.org/directory
    email: you@example.com
    privateKeySecretRef: { name: letsencrypt-key }
    solvers: [{ http01: { ingress: { class: traefik } } }]
---
apiVersion: traefik.io/v1alpha1
kind: Middleware
metadata: { name: rate-limit, namespace: shop }
spec:
  rateLimit: { average: 50, burst: 100 }      # per client IP
---
apiVersion: networking.k8s.io/v1
kind: Ingress
metadata:
  name: shop-api
  namespace: shop
  annotations:
    cert-manager.io/cluster-issuer: letsencrypt
    traefik.ingress.kubernetes.io/router.middlewares: shop-rate-limit@kubernetescrd
spec:
  ingressClassName: traefik
  tls: [{ hosts: [api.yourdomain.com], secretName: shop-tls }]
  rules:
    - host: api.yourdomain.com
      http:
        paths:
          - { path: /, pathType: Prefix, backend: { service: { name: shop-api, port: { number: 80 } } } }
```

### 6. Nightly backups

```yaml
apiVersion: batch/v1
kind: CronJob
metadata: { name: pg-backup, namespace: shop }
spec:
  schedule: "30 2 * * *"
  jobTemplate:
    spec:
      template:
        spec:
          restartPolicy: OnFailure
          containers:
            - name: dump
              image: postgres:16-alpine
              env: [{ name: PGPASSWORD, valueFrom: { secretKeyRef: { name: shop-secrets, key: DB_PASSWORD } } }]
              command: ["sh", "-c", "pg_dump -h postgres -U shop -Fc shop > /backup/shop-$(date +%F).dump && find /backup -name '*.dump' -mtime +7 -delete"]
              volumeMounts: [{ name: backup, mountPath: /backup }]
          volumes: [{ name: backup, hostPath: { path: /mnt/backups/postgres, type: DirectoryOrCreate } }]
```

A similar CronJob runs `mongodump`. Copy `/mnt/backups` off the VPS (rclone to a free object storage tier), because a backup on the same disk dies with the disk.

### 7. Migrations, deploy, verify

1. Build and push the image to GitHub Container Registry with GitHub Actions (free for public repos and a monthly quota for private).
2. Run Flyway as a one-off Job before rolling out; app pods keep `spring.flyway.enabled=false`.
3. `kubectl -n shop apply -f k8s/` then `kubectl -n shop rollout status deploy/shop-api`.
4. Load test (k6 or hey) and watch `kubectl -n shop get hpa -w`: replicas rise from 2 toward 6 and fall back after about 5 minutes.

Honest limits of one VPS: if the VPS dies, everything stops until it is back, and data is only as safe as the last off-site backup. When the shop earns money, the first upgrade is a second VPS as a k3s node plus Postgres streaming replication.

## Dynamic sizing: no hard-coded numbers

Three pieces make the setup adapt to whatever the VPS (or cluster) has:

1. **PgBouncer** in front of PostgreSQL, so the number of app pods no longer affects database connections.
2. **One sizing script** that reads the nodes’ total RAM and CPU and writes every limit (HPA max, heaps, caches) into Kustomize values.
3. **Self-sizing JVM and pools** inside the app, computed from the container’s own limits at startup.

With 8 GB the HPA ends at about 5 pods; with 16 GB at about 12; add a second VPS and rerun the script, and it grows again.

### 1. PgBouncer: connections stop depending on pod count

```yaml
apiVersion: apps/v1
kind: Deployment
metadata: { name: pgbouncer, namespace: shop }
spec:
  replicas: 1
  selector: { matchLabels: { app: pgbouncer } }
  template:
    metadata: { labels: { app: pgbouncer } }
    spec:
      containers:
        - name: pgbouncer
          image: bitnami/pgbouncer:1.23.1
          env:
            - { name: POSTGRESQL_HOST, value: postgres }
            - { name: POSTGRESQL_DATABASE, value: shop }
            - { name: POSTGRESQL_USERNAME, value: shop }
            - { name: POSTGRESQL_PASSWORD, valueFrom: { secretKeyRef: { name: shop-secrets, key: DB_PASSWORD } } }
            - { name: PGBOUNCER_DATABASE, value: shop }
            - { name: PGBOUNCER_POOL_MODE, value: transaction }
            - { name: PGBOUNCER_MAX_CLIENT_CONN, value: "5000" }
            - { name: PGBOUNCER_DEFAULT_POOL_SIZE, valueFrom: { configMapKeyRef: { name: shop-sizing, key: PG_POOL_SIZE } } }
          ports: [{ containerPort: 6432 }]
          resources: { limits: { memory: 128Mi } }
---
apiVersion: v1
kind: Service
metadata: { name: pgbouncer, namespace: shop }
spec: { selector: { app: pgbouncer }, ports: [{ port: 5432, targetPort: 6432 }] }
```

The app now connects to `pgbouncer` instead of `postgres`, and adds `prepareThreshold=0` because transaction pooling does not keep server-side prepared statements. Row locks (`SELECT ... FOR UPDATE`) still work: they live inside one transaction, and transaction pooling keeps the whole transaction on one server connection.

Postgres side, a rule of thumb that never needs changing per pod count: `max_connections = PG_POOL_SIZE + 20` (headroom for backups, admin, migrations).

### 2. One sizing script

Reads allocatable resources from the cluster, subtracts what the data stores and system need, and splits the rest into app pods. Rerun it after resizing the VPS or adding a node, then `kubectl apply -k`.

```bash
#!/usr/bin/env bash
# scripts/size.sh -> writes k8s/overlays/auto/sizing.env
set -euo pipefail

mi() { awk '{ v=$1; if (v ~ /Ki$/) print int(v/1024); else if (v ~ /Gi$/) print int(v)*1024; else print int(v) }'; }

TOTAL_MB=$(kubectl get nodes -o jsonpath='{range .items[*]}{.status.allocatable.memory}{"\n"}{end}' | mi | paste -sd+ | bc)
TOTAL_CPU=$(kubectl get nodes -o jsonpath='{range .items[*]}{.status.allocatable.cpu}{"\n"}{end}' | sed 's/m$//' | awk '{ s += ($1 > 100 ? $1/1000 : $1) } END { print int(s) }')

# Data stores scale with the machine, within sane bounds
PG_MB=$(( TOTAL_MB * 12 / 100 ));      (( PG_MB    < 1024 )) && PG_MB=1024
MONGO_MB=$(( TOTAL_MB * 8 / 100 ));    (( MONGO_MB < 768  )) && MONGO_MB=768
REDIS_MB=$(( TOTAL_MB * 5 / 100 ));    (( REDIS_MB < 512  )) && REDIS_MB=512
ES_MB=$(( TOTAL_MB * 15 / 100 ));      (( ES_MB    < 2048 )) && ES_MB=2048; (( ES_MB > 31744 )) && ES_MB=31744
SYSTEM_MB=1024

APP_POD_MB=768
APP_BUDGET_MB=$(( TOTAL_MB - PG_MB - MONGO_MB - REDIS_MB - ES_MB - SYSTEM_MB ))
HPA_MAX=$(( APP_BUDGET_MB * 90 / 100 / APP_POD_MB ))   # keep 10% free for rollouts
(( HPA_MAX < 2 )) && { echo "Not enough memory for 2 app pods"; exit 1; }
HPA_MIN=2

PG_POOL_SIZE=$(( TOTAL_CPU * 4 ));     (( PG_POOL_SIZE < 20 )) && PG_POOL_SIZE=20   # real DB connections

cat > k8s/overlays/auto/sizing.env <<EOF
HPA_MIN=$HPA_MIN
HPA_MAX=$HPA_MAX
APP_POD_MB=$APP_POD_MB
PG_MB=$PG_MB
PG_SHARED_BUFFERS_MB=$(( PG_MB / 4 ))
PG_MAX_CONNECTIONS=$(( PG_POOL_SIZE + 20 ))
PG_POOL_SIZE=$PG_POOL_SIZE
MONGO_MB=$MONGO_MB
MONGO_CACHE_GB=$(awk "BEGIN { printf \"%.2f\", $MONGO_MB * 0.5 / 1024 }")
REDIS_MB=$REDIS_MB
REDIS_MAXMEMORY_MB=$(( REDIS_MB * 80 / 100 ))
ES_MB=$ES_MB
ES_HEAP_MB=$(( ES_MB / 2 ))
EOF

echo "RAM ${TOTAL_MB} MB, CPU ${TOTAL_CPU} -> app pods ${HPA_MIN}..${HPA_MAX}, PG pool ${PG_POOL_SIZE}"
```

```yaml
# k8s/overlays/auto/kustomization.yaml
resources: [../../base]
configMapGenerator:
  - name: shop-sizing
    envs: [sizing.env]
    options: { disableNameSuffixHash: true }
replacements:
  - source: { kind: ConfigMap, name: shop-sizing, fieldPath: data.HPA_MAX }
    targets: [{ select: { kind: HorizontalPodAutoscaler, name: shop-api }, fieldPaths: [spec.maxReplicas] }]
  - source: { kind: ConfigMap, name: shop-sizing, fieldPath: data.HPA_MIN }
    targets: [{ select: { kind: HorizontalPodAutoscaler, name: shop-api }, fieldPaths: [spec.minReplicas] }]
```

The data-store containers read their numbers from the same ConfigMap through `envFrom` and use them in their start commands, for example:

```yaml
# postgres
args: ["sh", "-c", "exec docker-entrypoint.sh postgres -c max_connections=$PG_MAX_CONNECTIONS -c shared_buffers=${PG_SHARED_BUFFERS_MB}MB"]
# mongo
args: ["sh", "-c", "exec mongod --bind_ip_all --wiredTigerCacheSizeGB $MONGO_CACHE_GB"]
# redis
command: ["sh", "-c", "exec redis-server --appendonly yes --maxmemory ${REDIS_MAXMEMORY_MB}mb --maxmemory-policy noeviction --requirepass $REDIS_PASSWORD"]
# elasticsearch
env: [{ name: ES_JAVA_OPTS, value: "-Xms$(ES_HEAP_MB)m -Xmx$(ES_HEAP_MB)m" }]   # $(VAR) expands from envFrom
```

Memory limits on each StatefulSet use the matching `*_MB` value the same way (a Kustomize replacement per limit), so a limit and the process setting can never disagree.

### 3. App sizes itself from its container

No numbers in `application-k3s.yml`. The JVM takes a share of the container limit, and the Hikari pool is computed from the CPU the pod gets. Since PgBouncer absorbs connections, each pod’s pool only has to match its own concurrency.

```yaml
# application-k3s.yml
spring:
  datasource:
    url: jdbc:postgresql://pgbouncer.shop.svc.cluster.local:5432/shop?prepareThreshold=0
```

```java
// common/config/DataSourceSizingConfig.java
@Configuration
class DataSourceSizingConfig {
  /** Pool = 4 x available CPUs, between 10 and 50. Virtual threads queue cheaply on the pool. */
  @Bean
  BeanPostProcessor hikariSizer() {
    return new BeanPostProcessor() {
      @Override public Object postProcessBeforeInitialization(Object bean, String name) {
        if (bean instanceof HikariDataSource ds) {
          int cpus = Runtime.getRuntime().availableProcessors();   // container-aware in Java 21
          int size = Math.clamp(cpus * 4L, 10, 50);
          ds.setMaximumPoolSize(size);
          ds.setMinimumIdle(Math.max(2, size / 4));
        }
        return bean;
      }
    };
  }
}
```

The Deployment’s own memory limit comes from `APP_POD_MB` via a Kustomize replacement, and `-XX:MaxRAMPercentage=70` means the heap follows it automatically.

### Running it

```bash
./scripts/size.sh                    # e.g. "RAM 15872 MB, CPU 8 -> app pods 2..12, PG pool 32"
kubectl apply -k k8s/overlays/auto
kubectl -n shop get hpa shop-api     # MAXPODS shows the computed value
```

For a fully hands-off loop, run `size.sh` and `kubectl apply -k` from a small CronJob (service account with rights to read nodes and patch the `shop` namespace). Stores restart only when their numbers actually change, because a ConfigMap change rolls only the pods that use the changed keys if you add a checksum annotation per store.

## Product variants and data ownership

A product (“Classic T-shirt”) has option types (Size, Color) and variants (L/Red, M/Red, L/Blue). Each variant is a sellable SKU with its own price and stock. Cart lines, order lines, inventory and reservations all point to `variant_id`, never to the product.

Ownership is now unambiguous:

| Data | Owner | Why |
| --- | --- | --- |
| product, options, variants, SKU, price, active flag | PostgreSQL | money and stock must be transactional |
| description, rich attributes, images per color, SEO text | MongoDB, keyed by `productId` | flexible content, no money |
| search document | Elasticsearch, built from both | read model |

PostgreSQL never reads Mongo to decide a price, and Mongo never stores a price. The earlier `CatalogProduct.price` and `variants` fields are removed.

### Schema

```sql
-- V2__catalog.sql (replaces the earlier products table)
CREATE TABLE categories (
  id   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  name VARCHAR(120) NOT NULL UNIQUE
);

CREATE TABLE products (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  slug        VARCHAR(160) NOT NULL UNIQUE,          -- /p/classic-t-shirt
  name        VARCHAR(200) NOT NULL,
  category_id BIGINT REFERENCES categories(id),
  active      BOOLEAN NOT NULL DEFAULT TRUE,
  version     BIGINT NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE product_options (               -- Size, Color
  id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  product_id BIGINT NOT NULL REFERENCES products(id) ON DELETE CASCADE,
  name       VARCHAR(60) NOT NULL,
  position   SMALLINT NOT NULL,
  UNIQUE (product_id, name)
);

CREATE TABLE product_option_values (         -- S, M, L / Red, Blue
  id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  option_id  BIGINT NOT NULL REFERENCES product_options(id) ON DELETE CASCADE,
  value      VARCHAR(60) NOT NULL,
  swatch_hex CHAR(7),                        -- for color chips, nullable
  position   SMALLINT NOT NULL,
  UNIQUE (option_id, value)
);

CREATE TABLE product_variants (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  product_id  BIGINT NOT NULL REFERENCES products(id) ON DELETE CASCADE,
  sku         VARCHAR(64) NOT NULL UNIQUE,
  price       NUMERIC(12,2) NOT NULL CHECK (price > 0),
  mrp         NUMERIC(12,2) CHECK (mrp IS NULL OR mrp >= price),
  active      BOOLEAN NOT NULL DEFAULT TRUE,
  combo_key   VARCHAR(200) NOT NULL,          -- sorted value ids, e.g. '12-31'
  version     BIGINT NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (product_id, combo_key)              -- no two variants with the same Size+Color
);

CREATE TABLE variant_option_values (
  variant_id      BIGINT NOT NULL REFERENCES product_variants(id) ON DELETE CASCADE,
  option_value_id BIGINT NOT NULL REFERENCES product_option_values(id),
  PRIMARY KEY (variant_id, option_value_id)
);

CREATE INDEX idx_variants_product ON product_variants (product_id) WHERE active;
```

Inventory, reservations, cart items and order lines now use `variant_id` (column renamed from `product_id`, foreign key to `product_variants`). Order lines also snapshot `variant_label` (“L / Red”) next to the product name.

### Domain

```java
@Entity @Table(name = "products") @Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product extends BaseEntity {
  @Column(nullable = false, unique = true) private String slug;
  @Column(nullable = false) private String name;
  private Long categoryId;
  private boolean active = true;

  @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
  @OrderBy("position") private List<ProductOption> options = new ArrayList<>();

  @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
  private List<ProductVariant> variants = new ArrayList<>();

  @Builder
  private Product(String slug, String name, Long categoryId) {
    this.slug = Objects.requireNonNull(slug);
    this.name = Objects.requireNonNull(name);
    this.categoryId = categoryId;
  }

  public ProductOption addOption(String name, List<OptionValueSpec> values) {
    Preconditions.check(options.stream().noneMatch(o -> o.getName().equalsIgnoreCase(name)), "Option exists: " + name);
    var option = ProductOption.of(this, name, options.size(), values);
    options.add(option);
    return option;
  }

  /** Adds one sellable combination. Exactly one value per option, no duplicate combination. */
  public ProductVariant addVariant(String sku, BigDecimal price, BigDecimal mrp, Set<ProductOptionValue> values) {
    Preconditions.check(values.size() == options.size(), "Pick one value for every option");
    Preconditions.check(values.stream().map(v -> v.getOption()).distinct().count() == options.size(),
        "Pick one value per option");
    String key = ProductVariant.comboKey(values);
    Preconditions.check(variants.stream().noneMatch(v -> v.getComboKey().equals(key)), "This combination already exists");
    var variant = ProductVariant.builder().product(this).sku(sku)
        .price(MoneyUtils.normalize(price)).mrp(mrp == null ? null : MoneyUtils.normalize(mrp))
        .optionValues(values).build();
    variants.add(variant);
    return variant;
  }
}

public record OptionValueSpec(String value, String swatchHex) {}

@Entity @Table(name = "product_variants") @Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductVariant extends BaseEntity {
  @ManyToOne(fetch = FetchType.LAZY, optional = false) private Product product;
  @Column(nullable = false, unique = true) private String sku;
  @Column(nullable = false) private BigDecimal price;
  private BigDecimal mrp;
  private boolean active = true;
  @Column(nullable = false) private String comboKey;

  @ManyToMany
  @JoinTable(name = "variant_option_values",
      joinColumns = @JoinColumn(name = "variant_id"), inverseJoinColumns = @JoinColumn(name = "option_value_id"))
  private Set<ProductOptionValue> optionValues = new HashSet<>();

  @Builder
  private ProductVariant(Product product, String sku, BigDecimal price, BigDecimal mrp, Set<ProductOptionValue> optionValues) {
    this.product = product; this.sku = sku; this.price = price; this.mrp = mrp;
    this.optionValues = new HashSet<>(optionValues);
    this.comboKey = comboKey(optionValues);
  }

  static String comboKey(Collection<ProductOptionValue> values) {
    return values.stream().map(v -> String.valueOf(v.getId())).sorted().collect(Collectors.joining("-"));
  }

  public String label() {   // "L / Red" in option order
    return optionValues.stream()
        .sorted(Comparator.comparingInt(v -> v.getOption().getPosition()))
        .map(ProductOptionValue::getValue).collect(Collectors.joining(" / "));
  }
}
// ProductOption (name, position, values) and ProductOptionValue (value, swatchHex, position) are plain child entities.
```

### Product page API: one call, everything the page needs

`GET /api/products/{slug}` returns the options, every variant with its option values, price and stock status, and the Mongo content. The frontend switches variants locally, without another request.

```json
{
  "id": 101,
  "slug": "classic-t-shirt",
  "name": "Classic T-shirt",
  "options": [
    { "id": 1, "name": "Size",  "values": [ { "id": 11, "value": "M" }, { "id": 12, "value": "L" } ] },
    { "id": 2, "name": "Color", "values": [ { "id": 31, "value": "Red", "swatch": "#d32f2f" },
                                          { "id": 32, "value": "Blue", "swatch": "#1976d2" } ] }
  ],
  "variants": [
    { "id": 5001, "sku": "TS-L-RED",  "optionValueIds": [12, 31], "price": 499.00, "mrp": 699.00, "stock": "IN_STOCK" },
    { "id": 5002, "sku": "TS-M-RED",  "optionValueIds": [11, 31], "price": 499.00, "mrp": 699.00, "stock": "LOW_STOCK" },
    { "id": 5003, "sku": "TS-L-BLUE", "optionValueIds": [12, 32], "price": 549.00, "mrp": 699.00, "stock": "IN_STOCK" }
  ],
  "defaultVariantId": 5001,
  "content": { "description": "...", "imagesByOptionValue": { "31": ["red-1.jpg"], "32": ["blue-1.jpg"] } }
}
```

Stock is sent as a status (`IN_STOCK`, `LOW_STOCK`, `OUT_OF_STOCK`), not an exact count, so competitors cannot scrape inventory. The real check still happens at checkout with the row lock.

```java
public record ProductPageResponse(Long id, String slug, String name, List<OptionDto> options,
                                  List<VariantDto> variants, Long defaultVariantId, ProductContentDto content) {
  public record OptionDto(Long id, String name, List<ValueDto> values) {}
  public record ValueDto(Long id, String value, String swatch) {}
  public record VariantDto(Long id, String sku, List<Long> optionValueIds, BigDecimal price, BigDecimal mrp, StockStatus stock) {}
}

@Service @RequiredArgsConstructor
class ProductPageService {
  private final ProductRepository products;          // JPA, entity graph loads options + variants in one query
  private final StockQueryPort stock;                // inventory module: Map<variantId, available>
  private final ProductContentRepository content;    // Mongo

  @Cacheable(cacheNames = "product-page", key = "#slug")   // evicted by ProductChangedEvent
  @Transactional(readOnly = true)
  public ProductPageResponse get(String slug) {
    Product p = Preconditions.requireFound(products.findPageBySlug(slug), "Product", slug);
    var live = p.getVariants().stream().filter(ProductVariant::isActive).toList();
    Map<Long, Integer> available = stock.availableFor(live.stream().map(ProductVariant::getId).toList());

    var variants = live.stream().map(v -> new ProductPageResponse.VariantDto(
        v.getId(), v.getSku(),
        v.getOptionValues().stream().map(ProductOptionValue::getId).sorted().toList(),
        v.getPrice(), v.getMrp(), StockStatus.of(available.getOrDefault(v.getId(), 0)))).toList();

    Long defaultId = variants.stream().filter(v -> v.stock() != StockStatus.OUT_OF_STOCK)
        .map(ProductPageResponse.VariantDto::id).findFirst()
        .orElse(variants.isEmpty() ? null : variants.getFirst().id());

    return new ProductPageResponse(p.getId(), p.getSlug(), p.getName(), OptionMapper.toDtos(p.getOptions()),
        variants, defaultId, content.findByProductId(p.getId()).map(ContentMapper::toDto).orElse(null));
  }
}

public enum StockStatus {
  IN_STOCK, LOW_STOCK, OUT_OF_STOCK;
  private static final int LOW = 5;
  public static StockStatus of(int available) {
    return available <= 0 ? OUT_OF_STOCK : available <= LOW ? LOW_STOCK : IN_STOCK;
  }
}

// ProductRepository
@EntityGraph(attributePaths = {"options", "options.values", "variants", "variants.optionValues"})
@Query("select p from Product p where p.slug = :slug and p.active = true")
Optional<Product> findPageBySlug(@Param("slug") String slug);
```

Note: the stock part of a cached page goes stale. Cache the page for 60 seconds, or cache the product part only and fetch `stock` fresh; the second is used here for flash sales.

### Frontend: choosing Size and Color on one page

The page keeps the selected value per option. Picking a value finds the variant whose `optionValueIds` match the selection, and greys out values that have no in-stock variant with the other current choices. The URL carries `?variant=5003`, so a shared link opens the same color and size.

```tsx
// Next.js / React
function useVariantPicker(page: ProductPage) {
  const initial = page.variants.find(v => v.id === page.defaultVariantId)!;
  const [selected, setSelected] = useState<Record<number, number>>(() =>
    Object.fromEntries(page.options.map(o => [o.id, o.values.find(v => initial.optionValueIds.includes(v.id))!.id])));

  const ids = Object.values(selected);
  const variant = page.variants.find(v => ids.every(id => v.optionValueIds.includes(id)));

  // A value is selectable if some in-stock variant has it together with the other current choices
  const isAvailable = (optionId: number, valueId: number) =>
    page.variants.some(v => v.stock !== "OUT_OF_STOCK" &&
      v.optionValueIds.includes(valueId) &&
      Object.entries(selected).every(([o, val]) => Number(o) === optionId || v.optionValueIds.includes(val)));

  const choose = (optionId: number, valueId: number) => setSelected(s => ({ ...s, [optionId]: valueId }));
  return { selected, variant, isAvailable, choose };
}

export function VariantSelector({ page }: { page: ProductPage }) {
  const { selected, variant, isAvailable, choose } = useVariantPicker(page);
  return (
    <div>
      {page.options.map(opt => (
        <fieldset key={opt.id}>
          <legend>{opt.name}</legend>
          {opt.values.map(val => (
            <button key={val.id}
              aria-pressed={selected[opt.id] === val.id}
              disabled={!isAvailable(opt.id, val.id)}
              style={val.swatch ? { background: val.swatch } : undefined}
              onClick={() => choose(opt.id, val.id)}>
              {val.value}
            </button>
          ))}
        </fieldset>
      ))}
      <p>{variant ? `₹${variant.price}` : "This combination is not available"}</p>
      <AddToCartButton variantId={variant?.id} disabled={!variant || variant.stock === "OUT_OF_STOCK"} />
    </div>
  );
}
```

Images switch with color through `content.imagesByOptionValue[selectedColorValueId]`.

### Admin: create a product with variants in one request

```json
POST /api/admin/products
{
  "slug": "classic-t-shirt", "name": "Classic T-shirt", "categoryId": 3,
  "options": [ { "name": "Size", "values": ["M", "L"] },
               { "name": "Color", "values": [ { "value": "Red", "swatch": "#d32f2f" }, { "value": "Blue", "swatch": "#1976d2" } ] } ],
  "variants": [
    { "sku": "TS-L-RED",  "price": 499, "mrp": 699, "values": { "Size": "L", "Color": "Red" },  "initialStock": 40 },
    { "sku": "TS-M-RED",  "price": 499, "mrp": 699, "values": { "Size": "M", "Color": "Red" },  "initialStock": 25 },
    { "sku": "TS-L-BLUE", "price": 549, "mrp": 699, "values": { "Size": "L", "Color": "Blue" }, "initialStock": 30 }
  ]
}
```

One transaction creates the product, options, variants and their inventory rows, then publishes `ProductChangedEvent` (through the transactional outbox) for Mongo, search, cache and the Bloom filter.

## Bloom filter readiness

Bug: during warm-up the filter is still filling, so a real product could be answered with 404. Fix: the filter reports itself not ready until a completed warm-up marker exists in Redis, and an unready filter always answers “maybe”. The marker carries a generation number, so a rebuild into a new key is swapped in atomically.

```java
public class RedisBloomFilter<T> implements MembershipFilter<T> {
  private final RBloomFilter<T> delegate;
  private final RBucket<Boolean> readyFlag;     // "bloom:<name>:ready"
  private final MeterRegistry meters;
  private final String name;
  private volatile boolean ready;               // cached; refreshed by the warm-up and a 30 s check

  @Override
  public boolean mightContain(T value) {
    if (!ready && !(ready = Boolean.TRUE.equals(readyFlag.get()))) {
      meters.counter("bloom.check", "filter", name, "result", "not_ready").increment();
      return true;                              // not warmed: never claim absence
    }
    try {
      boolean hit = delegate.contains(value);
      meters.counter("bloom.check", "filter", name, "result", hit ? "maybe" : "no").increment();
      return hit;
    } catch (RedisException e) {
      meters.counter("bloom.error", "filter", name).increment();
      return true;                              // fail open
    }
  }

  public void markReady()  { readyFlag.set(true); ready = true; }
  public void markStale()  { readyFlag.delete(); ready = false; }
}
```

```java
// BloomWarmUp: items written during warm-up are not lost, because the AFTER_COMMIT
// listeners add to the same filter while the warm-up streams old rows. Ready is set last.
PageUtils.forEachPage(users::findAllEmails, PAGE, emailFilter::addAll);
emailFilter.markReady();
PageUtils.forEachPage(products::findAllActiveIds, PAGE, productIdFilter::addAll);
productIdFilter.markReady();
```

If Redis is flushed (the ready key disappears with the filter), every pod sees “not ready” within 30 s and falls back to the database until the next warm-up, which a scheduled check triggers.

## Payment webhook: amount, currency and order checks

Bug: a successful webhook marked the order paid without checking the paid amount. Fix: the gateway event carries amount and currency, and the service compares them to the order in minor units before any state change. A mismatch is recorded and alerted, never accepted.

```java
public record GatewayEvent(String eventId, String gatewayRef, Long orderId,
                           GatewayStatus status, long amountMinor, String currency) {}

@Transactional
public void onWebhook(PaymentMethod method, String payload, String signature) {
  GatewayEvent ev = factory.of(method).parseAndVerify(payload, signature);   // HMAC, constant-time compare

  // Idempotency: insert first, a duplicate violates the PK and we stop.
  if (webhooks.insertIfAbsent(ev.eventId(), clock.instant()) == 0) return;

  Order order = orders.lockById(ev.orderId()).orElseThrow(() -> new NotFoundException("Order", ev.orderId()));
  Payment payment = payments.findByOrderIdAndGatewayRef(order.getId(), ev.gatewayRef())
      .orElseThrow(() -> new PaymentMismatchException("Unknown gateway reference", ev));

  if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
    if (ev.status() == GatewayStatus.CAPTURED) refunds.requestAutomaticRefund(payment, ev);  // paid after expiry
    return;
  }

  switch (ev.status()) {
    case CAPTURED -> {
      long expected = MoneyUtils.toMinorUnits(order.getTotal());
      if (ev.amountMinor() != expected || !MoneyUtils.DEFAULT_CURRENCY.equals(ev.currency())) {
        payment.markMismatch(ev.amountMinor(), ev.currency());
        throw new PaymentMismatchException("Paid %d %s, expected %d %s"
            .formatted(ev.amountMinor(), ev.currency(), expected, MoneyUtils.DEFAULT_CURRENCY), ev);
      }
      payment.markCaptured(ev.amountMinor());
      order.moveTo(OrderStatus.PAID);
      stock.commit(order.getId());
    }
    case FAILED -> {
      payment.markFailed();
      order.moveTo(OrderStatus.CANCELLED);
      stock.release(order.getId());
    }
    case PENDING -> { /* wait for the final event */ }
  }
}

// ProcessedWebhookRepository: race-free idempotency in PostgreSQL
@Modifying
@Query(value = "INSERT INTO processed_webhooks(event_id, processed_at) VALUES (:id, :at) ON CONFLICT DO NOTHING",
       nativeQuery = true)
int insertIfAbsent(@Param("id") String eventId, @Param("at") Instant at);
```

`PaymentMismatchException` extends `AppException` with `ErrorCode.PAYMENT_FAILED`, is logged at ERROR with the event id, and increments a `payment.mismatch` metric that has an alert. The `Payment` entity (one per attempt: order id, gateway ref, expected amount, status) is created in `startPayment` before the gateway call, so every webhook can be matched.

A reconciliation job also polls the gateway every 10 minutes for payments still `PENDING` after 15 minutes, because webhooks can be lost.

## Stock exception and order response

```java
public class InsufficientStockException extends BusinessException {
  public InsufficientStockException(Long variantId, int wanted, int left) {
    super(ErrorCode.INSUFFICIENT_STOCK, "Only %d left".formatted(left),
          Map.of("variantId", variantId, "wanted", wanted, "available", left));
  }
  public InsufficientStockException(Collection<Long> variantIds) {
    super(ErrorCode.INSUFFICIENT_STOCK, "Some items are sold out", Map.of("variantIds", List.copyOf(variantIds)));
  }
}

public record OrderResponse(Long id, OrderStatus status, BigDecimal total, List<Line> lines, Instant createdAt) {
  public record Line(Long variantId, String productName, String variantLabel, BigDecimal unitPrice, int quantity) {}
  public static OrderResponse of(Order o) {
    return new OrderResponse(o.getId(), o.getStatus(), o.getTotal(),
        o.getLines().stream().map(l -> new Line(l.getVariantId(), l.getProductName(), l.getVariantLabel(),
            l.getUnitPrice(), l.getQuantity())).toList(), o.getCreatedAt());
  }
}
```

Also fixed across the code: `Order.total` uses `MoneyUtils.sum`, all `product_id` stock references became `variant_id`, and `MoneyUtils.toMinorUnits` is the only path for amounts sent to gateways.

## Transactional outbox (no lost events)

Bug: events were in-memory, so a crash between commit and listener lost updates to Mongo, search, cache and Bloom filters. Fix: every event is written to an `outbox` table in the same transaction as the business change. A relay on each pod claims batches with `FOR UPDATE SKIP LOCKED`, so pods share the work without double-processing, and dispatches to projectors. Delivery is at-least-once; projectors are idempotent.

```sql
-- V7__outbox.sql
CREATE TABLE outbox (
  id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  aggregate     VARCHAR(40)  NOT NULL,        -- 'product', 'order', 'user'
  aggregate_id  VARCHAR(64)  NOT NULL,
  event_type    VARCHAR(80)  NOT NULL,
  payload       JSONB        NOT NULL,
  created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
  attempts      INT          NOT NULL DEFAULT 0,
  next_try_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
  processed_at  TIMESTAMPTZ,
  last_error    TEXT
);
CREATE INDEX idx_outbox_pending ON outbox (next_try_at, id) WHERE processed_at IS NULL;
```

```java
/** Called inside the business transaction. Mandatory propagation: fails fast if no tx. */
@Component @RequiredArgsConstructor
public class OutboxPublisher {
  private final OutboxRepository outbox;
  private final ObjectMapper json;

  @Transactional(propagation = Propagation.MANDATORY)
  public void publish(DomainEvent event) {
    outbox.save(OutboxMessage.builder()
        .aggregate(event.aggregate()).aggregateId(event.aggregateId())
        .eventType(event.getClass().getSimpleName())
        .payload(json.valueToTree(event))
        .build());
  }
}

public sealed interface DomainEvent permits ProductChangedEvent, OrderStatusChangedEvent, UserRegisteredEvent {
  String aggregate();
  String aggregateId();
}

@Component @RequiredArgsConstructor @Slf4j
class OutboxRelay {
  private static final int BATCH = 200;
  private static final int MAX_ATTEMPTS = 10;
  private final OutboxRepository outbox;
  private final EventDispatcher dispatcher;     // routes by event type to Projector beans
  private final TransactionTemplate tx;
  private final Clock clock;

  @Scheduled(fixedDelayString = "PT0.5S")
  void drain() {
    int handled;
    do { handled = tx.execute(s -> processBatch()); } while (handled == BATCH);   // catch up quickly under load
  }

  private int processBatch() {
    List<OutboxMessage> batch = outbox.claimBatch(clock.instant(), BATCH);       // FOR UPDATE SKIP LOCKED
    for (OutboxMessage m : batch) {
      try {
        dispatcher.dispatch(m);
        m.markProcessed(clock.instant());
      } catch (RuntimeException e) {
        m.markFailed(e, clock.instant(), MAX_ATTEMPTS);   // exponential backoff via next_try_at
        if (m.getAttempts() >= MAX_ATTEMPTS) log.error("Outbox {} parked after {} attempts", m.getId(), MAX_ATTEMPTS, e);
      }
    }
    return batch.size();
  }
}

interface OutboxRepository extends JpaRepository<OutboxMessage, Long> {
  @Query(value = """
      SELECT * FROM outbox
      WHERE processed_at IS NULL AND next_try_at <= :now AND attempts < 10
      ORDER BY id
      LIMIT :limit
      FOR UPDATE SKIP LOCKED""", nativeQuery = true)
  List<OutboxMessage> claimBatch(@Param("now") Instant now, @Param("limit") int limit);

  @Modifying
  @Query(value = "DELETE FROM outbox WHERE processed_at < :before", nativeQuery = true)
  int purgeProcessed(@Param("before") Instant before);    // nightly, keeps 7 days
}
```

```java
// Projectors are idempotent: they upsert by id and skip stale versions.
@Component @RequiredArgsConstructor
class ProductSearchProjector implements Projector<ProductChangedEvent> {
  private final ElasticsearchOperations es;
  @Override
  public void project(ProductChangedEvent e) {
    es.save(SearchMapper.toDoc(e));   // doc id = productId, external version = e.version(): older events are rejected
  }
}
```

Dispatch happens outside the business transaction but inside the relay’s own, so a projector failure never rolls back an order. Note on ordering: within one aggregate, `ORDER BY id` plus the version check in projectors keeps the newest state winning even if two pods process neighbouring rows.

All `@TransactionalEventListener(AFTER_COMMIT)` listeners in earlier sections now become `Projector` beans fed by the relay. The Bloom filter and cache updates included. If Kafka is added later, the relay publishes to a topic instead of calling projectors, and nothing else changes.

## High traffic: 5,000 concurrent users

Target: 5,000 concurrent users with p95 under 300 ms for reads and under 800 ms for checkout, error rate under 0.1%. At a typical 1 request per user every 5 s that is about 1,000 requests/s, mostly reads. Spring MVC on virtual threads handles this; WebFlux is not used because JPA and JDBC are blocking and the bottleneck is the database, not threads.

### Where requests go

| Request | Share | Served from |
| --- | --- | --- |
| Product list, search | \~45% | Elasticsearch + Redis cache |
| Product page | \~35% | Redis (product part) + Postgres stock read |
| Cart | \~12% | Redis hash per user |
| Checkout, payment | \~3% | Postgres with row locks, behind the Redis stock gate |
| Auth, account | \~5% | Postgres via PgBouncer |

Only about 1 in 30 requests needs a write transaction, which is what keeps Postgres comfortable.

### App and JVM

```yaml
spring:
  threads.virtual.enabled: true
  jpa:
    open-in-view: false
    properties:
      hibernate:
        jdbc.batch_size: 50
        order_inserts: true
        order_updates: true
        default_batch_fetch_size: 100       # kills N+1 on lazy collections
        query.in_clause_parameter_padding: true
        query.plan_cache_max_size: 4096
        connection.provider_disables_autocommit: true
  datasource.hikari:
    auto-commit: false
    connection-timeout: 2000                # fail fast instead of piling up
    leak-detection-threshold: 20000
  cache.redis.time-to-live: 10m
server:
  tomcat:
    max-connections: 10000
    accept-count: 1000
    connection-timeout: 5s
  compression: { enabled: true, mime-types: application/json, min-response-size: 1KB }
  http2.enabled: true
```

Rules enforced in code review and by ArchUnit tests:

1. No network call inside `@Transactional` (gateway, Redis gate, Elasticsearch).
2. Every list endpoint is paginated through `PageUtils.safe`, max 100.
3. Read paths use `@Transactional(readOnly = true)`, which skips dirty checking and lets a read replica be added later.
4. DTO projections (records) for lists, never full entities.
5. No `synchronized` around I/O (pins virtual threads); `ReentrantLock` or DB locks only.

### Bulkheads: one slow dependency cannot take the app down

Virtual threads are unlimited, so limits must be explicit. Semaphores cap how many requests can wait on each dependency at once.

```java
@Configuration
class ResilienceConfig {
  @Bean Bulkhead dbBulkhead()      { return Bulkhead.of("db",      cfg(200)); }   // ~ pool size x 8
  @Bean Bulkhead gatewayBulkhead() { return Bulkhead.of("gateway", cfg(100)); }
  @Bean Bulkhead searchBulkhead()  { return Bulkhead.of("search",  cfg(300)); }

  private static BulkheadConfig cfg(int max) {
    return BulkheadConfig.custom().maxConcurrentCalls(max).maxWaitDuration(Duration.ofMillis(500)).build();
  }
}
// Full bulkhead -> BulkheadFullException -> GlobalExceptionHandler -> 503 with Retry-After: 1
```

Payment gateway calls also get a Resilience4j circuit breaker (opens at 50% failures over 20 calls) and a retry only for idempotent status queries, never for creating a charge.

### Database tuning (PostgreSQL)

```sql
-- Indexes for every hot query
CREATE INDEX idx_products_active_category ON products (category_id, id) WHERE active;
CREATE INDEX idx_variants_product_active ON product_variants (product_id) WHERE active;
CREATE INDEX idx_inventory_variant ON inventory (variant_id) INCLUDE (available);   -- index-only stock reads
CREATE INDEX idx_orders_user_created ON orders (user_id, created_at DESC, id DESC);
CREATE INDEX idx_order_lines_order ON order_lines (order_id);
CREATE INDEX idx_payments_pending ON payments (created_at) WHERE status = 'PENDING';
CREATE INDEX idx_reservation_held_expiry ON stock_reservations (expires_at) WHERE status = 'HELD';

-- Hot tables: autovacuum earlier so dead rows from stock updates never pile up
ALTER TABLE inventory          SET (autovacuum_vacuum_scale_factor = 0.01, fillfactor = 80);
ALTER TABLE stock_reservations SET (autovacuum_vacuum_scale_factor = 0.02);
ALTER TABLE outbox             SET (autovacuum_vacuum_scale_factor = 0.02);
```

`fillfactor = 80` on `inventory` leaves room on each page so stock updates are HOT updates (no index churn).

```conf
# postgresql.conf additions (values from the sizing script, shown for 16 GB)
work_mem = 16MB
maintenance_work_mem = 256MB
effective_cache_size = 4GB
random_page_cost = 1.1              # SSD
wal_compression = on
checkpoint_completion_target = 0.9
statement_timeout = 5s              # nothing should run longer in OLTP
idle_in_transaction_session_timeout = 10s
lock_timeout = 3s
shared_preload_libraries = 'pg_stat_statements'
log_min_duration_statement = 200ms  # every slow query is logged
```

### Caching

| What | Where | TTL | Invalidation |
| --- | --- | --- | --- |
| Product page (no stock) | Redis | 10 min | outbox `ProductChangedEvent` |
| Category list | Caffeine in each pod + Redis | 5 min | event |
| Stock status | not cached | n/a | always live, index-only read |
| Search results | Elasticsearch request cache | refresh interval 1 s | automatic |

Cache stampede protection: Caffeine `refreshAfterWrite` locally, and in Redis a short lock key (`SET NX PX 3000`) so only one pod rebuilds an expired entry while others serve the old value.

### Rate limiting

Traefik limits per IP at the edge. Inside the app, Bucket4j on Redis limits per user: 10 checkouts per minute, 5 login attempts per minute per email, 100 requests per second per user overall. Exceeding returns 429 with `Retry-After`.

### Load test with k6

```javascript
// loadtest/shop.js   run: k6 run loadtest/shop.js
import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
  scenarios: {
    browse:   { executor: 'ramping-vus', exec: 'browse',   startVUs: 0,
                stages: [{ duration: '3m', target: 4500 }, { duration: '10m', target: 4500 }, { duration: '2m', target: 0 }] },
    checkout: { executor: 'ramping-vus', exec: 'checkout', startVUs: 0,
                stages: [{ duration: '3m', target: 500 },  { duration: '10m', target: 500 },  { duration: '2m', target: 0 }] },
  },
  thresholds: {
    'http_req_failed': ['rate<0.001'],
    'http_req_duration{scenario:browse}': ['p(95)<300'],
    'http_req_duration{scenario:checkout}': ['p(95)<800'],
  },
};

const BASE = __ENV.BASE_URL || 'https://api.yourdomain.com';

export function browse() {
  const list = http.get(`${BASE}/api/products?page=0&size=20`);
  check(list, { 'list 200': r => r.status === 200 });
  const page = http.get(`${BASE}/api/products/classic-t-shirt`);
  check(page, { 'page 200': r => r.status === 200 });
  sleep(Math.random() * 4 + 3);
}

export function checkout() {
  const token = login();
  const h = { headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' } };
  http.post(`${BASE}/api/cart/items`, JSON.stringify({ variantId: 5001, quantity: 1 }), h);
  const res = http.post(`${BASE}/api/orders/checkout`, null,
      { headers: { ...h.headers, 'Idempotency-Key': `${__VU}-${__ITER}` } });
  check(res, { 'order created or sold out': r => r.status === 201 || r.status === 422 });
  sleep(5);
}
// login() posts to /api/auth/login with a pre-seeded test user per VU
```

After the run, three checks prove correctness, not only speed:

```sql
-- 1. Never oversold
SELECT variant_id FROM inventory WHERE available < 0;                         -- must be empty
-- 2. Every reserved unit belongs to a live order
SELECT i.variant_id, i.reserved, COALESCE(SUM(r.quantity), 0) AS held
FROM inventory i LEFT JOIN stock_reservations r ON r.variant_id = i.variant_id AND r.status = 'HELD'
GROUP BY i.variant_id, i.reserved HAVING i.reserved <> COALESCE(SUM(r.quantity), 0);   -- must be empty
-- 3. No stuck events
SELECT count(*) FROM outbox WHERE processed_at IS NULL AND created_at < now() - interval '1 minute';  -- must be 0
```

A 16 GB VPS should reach the target with the gate and caches on. If p95 misses, `pg_stat_statements` names the slowest query first; fix that before adding hardware.

## Complete pom.xml

Replaces the earlier partial pom. Versions come from the Spring Boot BOM where possible.

```xml
<project>
  <modelVersion>4.0.0</modelVersion>
  <parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.3.5</version>
  </parent>
  <groupId>com.shop</groupId>
  <artifactId>shop</artifactId>
  <version>1.0.0</version>

  <properties>
    <java.version>21</java.version>
    <jjwt.version>0.12.6</jjwt.version>
    <redisson.version>3.37.0</redisson.version>
    <shedlock.version>5.16.0</shedlock.version>
    <resilience4j.version>2.2.0</resilience4j.version>
    <bucket4j.version>8.10.1</bucket4j.version>
    <archunit.version>1.3.0</archunit.version>
    <sonar.coverage.jacoco.xmlReportPaths>${project.build.directory}/site/jacoco/jacoco.xml</sonar.coverage.jacoco.xmlReportPaths>
  </properties>

  <dependencies>
    <!-- web, data, security -->
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-web</artifactId></dependency>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-validation</artifactId></dependency>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-security</artifactId></dependency>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-jpa</artifactId></dependency>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-mongodb</artifactId></dependency>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-elasticsearch</artifactId></dependency>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-cache</artifactId></dependency>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-actuator</artifactId></dependency>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-aop</artifactId></dependency>
    <dependency><groupId>org.springframework.retry</groupId><artifactId>spring-retry</artifactId></dependency>

    <!-- database -->
    <dependency><groupId>org.postgresql</groupId><artifactId>postgresql</artifactId><scope>runtime</scope></dependency>
    <dependency><groupId>org.flywaydb</groupId><artifactId>flyway-core</artifactId></dependency>
    <dependency><groupId>org.flywaydb</groupId><artifactId>flyway-database-postgresql</artifactId></dependency>

    <!-- redis, locks, cache -->
    <dependency><groupId>org.redisson</groupId><artifactId>redisson-spring-boot-starter</artifactId><version>${redisson.version}</version></dependency>
    <dependency><groupId>com.github.ben-manes.caffeine</groupId><artifactId>caffeine</artifactId></dependency>
    <dependency><groupId>net.javacrumbs.shedlock</groupId><artifactId>shedlock-spring</artifactId><version>${shedlock.version}</version></dependency>
    <dependency><groupId>net.javacrumbs.shedlock</groupId><artifactId>shedlock-provider-jdbc-template</artifactId><version>${shedlock.version}</version></dependency>

    <!-- resilience, rate limiting -->
    <dependency><groupId>io.github.resilience4j</groupId><artifactId>resilience4j-spring-boot3</artifactId><version>${resilience4j.version}</version></dependency>
    <dependency><groupId>com.bucket4j</groupId><artifactId>bucket4j-redis</artifactId><version>${bucket4j.version}</version></dependency>

    <!-- jwt -->
    <dependency><groupId>io.jsonwebtoken</groupId><artifactId>jjwt-api</artifactId><version>${jjwt.version}</version></dependency>
    <dependency><groupId>io.jsonwebtoken</groupId><artifactId>jjwt-impl</artifactId><version>${jjwt.version}</version><scope>runtime</scope></dependency>
    <dependency><groupId>io.jsonwebtoken</groupId><artifactId>jjwt-jackson</artifactId><version>${jjwt.version}</version><scope>runtime</scope></dependency>

    <!-- observability -->
    <dependency><groupId>io.micrometer</groupId><artifactId>micrometer-registry-prometheus</artifactId></dependency>
    <dependency><groupId>io.micrometer</groupId><artifactId>micrometer-tracing-bridge-otel</artifactId></dependency>

    <dependency><groupId>org.projectlombok</groupId><artifactId>lombok</artifactId><optional>true</optional></dependency>

    <!-- tests -->
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-test</artifactId><scope>test</scope></dependency>
    <dependency><groupId>org.springframework.security</groupId><artifactId>spring-security-test</artifactId><scope>test</scope></dependency>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-testcontainers</artifactId><scope>test</scope></dependency>
    <dependency><groupId>org.testcontainers</groupId><artifactId>postgresql</artifactId><scope>test</scope></dependency>
    <dependency><groupId>org.testcontainers</groupId><artifactId>mongodb</artifactId><scope>test</scope></dependency>
    <dependency><groupId>org.testcontainers</groupId><artifactId>elasticsearch</artifactId><scope>test</scope></dependency>
    <dependency><groupId>com.redis</groupId><artifactId>testcontainers-redis</artifactId><version>2.2.2</version><scope>test</scope></dependency>
    <dependency><groupId>com.tngtech.archunit</groupId><artifactId>archunit-junit5</artifactId><version>${archunit.version}</version><scope>test</scope></dependency>
  </dependencies>

  <build>
    <plugins>
      <plugin>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-maven-plugin</artifactId>
        <configuration><excludes><exclude><groupId>org.projectlombok</groupId><artifactId>lombok</artifactId></exclude></excludes></configuration>
      </plugin>
      <plugin>
        <groupId>org.apache.maven.plugins</groupId>
        <artifactId>maven-failsafe-plugin</artifactId>
        <executions><execution><goals><goal>integration-test</goal><goal>verify</goal></goals></execution></executions>
      </plugin>
      <plugin>
        <groupId>org.jacoco</groupId>
        <artifactId>jacoco-maven-plugin</artifactId>
        <version>0.8.12</version>
        <executions>
          <execution><id>prepare</id><goals><goal>prepare-agent</goal><goal>prepare-agent-integration</goal></goals></execution>
          <execution><id>report</id><phase>verify</phase><goals><goal>report</goal></goals></execution>
          <execution>
            <id>check</id><phase>verify</phase><goals><goal>check</goal></goals>
            <configuration><rules><rule><element>BUNDLE</element><limits>
              <limit><counter>LINE</counter><value>COVEREDRATIO</value><minimum>0.80</minimum></limit>
              <limit><counter>BRANCH</counter><value>COVEREDRATIO</value><minimum>0.70</minimum></limit>
            </limits></rule></rules></configuration>
          </execution>
        </executions>
      </plugin>
      <plugin>
        <groupId>org.sonarsource.scanner.maven</groupId>
        <artifactId>sonar-maven-plugin</artifactId>
        <version>4.0.0.4121</version>
      </plugin>
    </plugins>
  </build>
</project>
```

ShedLock also needs its table:

```sql
-- V8__shedlock.sql
CREATE TABLE shedlock (
  name       VARCHAR(64)  PRIMARY KEY,
  lock_until TIMESTAMPTZ  NOT NULL,
  locked_at  TIMESTAMPTZ  NOT NULL,
  locked_by  VARCHAR(255) NOT NULL
);
```

## Remaining migrations

```sql
-- V1__users.sql
CREATE TABLE users (
  id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  email         VARCHAR(254) NOT NULL,
  password_hash VARCHAR(100) NOT NULL,
  full_name     VARCHAR(120) NOT NULL,
  role          VARCHAR(20)  NOT NULL CHECK (role IN ('CUSTOMER','ADMIN')),
  enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
  version       BIGINT       NOT NULL DEFAULT 0,
  created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uk_users_email ON users (lower(email));

-- V4__orders.sql
CREATE TABLE cart_items (
  id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id    BIGINT NOT NULL REFERENCES users(id),
  variant_id BIGINT NOT NULL REFERENCES product_variants(id),
  quantity   INT    NOT NULL CHECK (quantity BETWEEN 1 AND 20),
  version    BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (user_id, variant_id)
);

CREATE TABLE orders (
  id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id         BIGINT NOT NULL REFERENCES users(id),
  idempotency_key VARCHAR(100) NOT NULL UNIQUE,
  status          VARCHAR(20)  NOT NULL,
  total           NUMERIC(12,2) NOT NULL CHECK (total >= 0),
  version         BIGINT NOT NULL DEFAULT 0,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE order_lines (
  id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  order_id      BIGINT NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
  variant_id    BIGINT NOT NULL REFERENCES product_variants(id),
  product_name  VARCHAR(200) NOT NULL,
  variant_label VARCHAR(200) NOT NULL,
  unit_price    NUMERIC(12,2) NOT NULL,
  quantity      INT NOT NULL CHECK (quantity > 0),
  version       BIGINT NOT NULL DEFAULT 0,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- V5__payments.sql
CREATE TABLE payments (
  id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  order_id        BIGINT NOT NULL REFERENCES orders(id),
  method          VARCHAR(20) NOT NULL,
  gateway_ref     VARCHAR(100) NOT NULL UNIQUE,
  expected_minor  BIGINT NOT NULL,
  captured_minor  BIGINT,
  currency        CHAR(3) NOT NULL,
  status          VARCHAR(20) NOT NULL CHECK (status IN ('PENDING','CAPTURED','FAILED','MISMATCH','REFUNDED')),
  version         BIGINT NOT NULL DEFAULT 0,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE processed_webhooks (
  event_id     VARCHAR(100) PRIMARY KEY,
  processed_at TIMESTAMPTZ NOT NULL
);
```

The cart lives in Redis for speed; `cart_items` is its durable copy, written behind with a 2 s debounce, so a Redis restart never empties carts.

## Tests

Three layers. Unit tests for domain rules (fast, no Spring). Integration tests with Testcontainers against real PostgreSQL, Mongo, Redis and Elasticsearch. Architecture tests with ArchUnit so rules cannot silently break.

```java
// Unit: domain invariants
class InventoryTest {
  @Test void reserveMovesStockToReserved() {
    Inventory inv = InventoryFixtures.withAvailable(10);
    inv.reserve(3);
    assertThat(inv.getAvailable()).isEqualTo(7);
    assertThat(inv.getReserved()).isEqualTo(3);
  }
  @Test void cannotReserveMoreThanAvailable() {
    Inventory inv = InventoryFixtures.withAvailable(2);
    assertThatThrownBy(() -> inv.reserve(3)).isInstanceOf(InsufficientStockException.class);
    assertThat(inv.getAvailable()).isEqualTo(2);
  }
}

class OrderStatusTest {
  @ParameterizedTest
  @CsvSource({"PENDING_PAYMENT,PAID,true", "PAID,PENDING_PAYMENT,false", "CANCELLED,PAID,false", "DELIVERED,REFUNDED,true"})
  void transitions(OrderStatus from, OrderStatus to, boolean allowed) {
    assertThat(from.canMoveTo(to)).isEqualTo(allowed);
  }
}
```

```java
// Integration: the most important test in the project. 200 buyers, 50 units, never oversold.
@SpringBootTest @Testcontainers
class ConcurrentCheckoutIT extends AbstractIntegrationTest {
  @Autowired GatedCheckoutService checkout;
  @Autowired InventoryRepository inventory;
  @Autowired TestData data;

  @Test
  void neverOversellsUnderContention() throws Exception {
    long variantId = data.variantWithStock(50);
    List<Long> buyers = data.usersWithCartItem(200, variantId, 1);

    try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
      var start = new CountDownLatch(1);
      List<Future<Boolean>> results = buyers.stream().map(u -> exec.submit(() -> {
        start.await();
        try { checkout.checkout(u, "key-" + u); return true; }
        catch (InsufficientStockException e) { return false; }
      })).toList();
      start.countDown();

      long succeeded = 0;
      for (Future<Boolean> f : results) if (f.get(30, TimeUnit.SECONDS)) succeeded++;

      assertThat(succeeded).isEqualTo(50);
      Inventory inv = inventory.findByVariantId(variantId).orElseThrow();
      assertThat(inv.getAvailable()).isZero();
      assertThat(inv.getReserved()).isEqualTo(50);
    }
  }

  @Test
  void sameIdempotencyKeyCreatesOneOrder() { /* two parallel calls, same key -> one order id */ }

  @Test
  void webhookWithWrongAmountIsRejected() { /* CAPTURED with amount-1 -> PaymentMismatchException, order stays PENDING_PAYMENT */ }

  @Test
  void duplicateWebhookIsIgnored() { /* same event id twice -> one state change */ }
}

// One shared container set for all ITs: starts once, keeps the suite fast
@Testcontainers
abstract class AbstractIntegrationTest {
  @Container @ServiceConnection static PostgreSQLContainer<?> pg = new PostgreSQLContainer<>("postgres:16-alpine");
  @Container @ServiceConnection static MongoDBContainer mongo = new MongoDBContainer("mongo:7");
  @Container @ServiceConnection static RedisContainer redis = new RedisContainer("redis:7-alpine");
  @Container @ServiceConnection static ElasticsearchContainer es =
      new ElasticsearchContainer("docker.elastic.co/elasticsearch/elasticsearch:8.15.0").withEnv("xpack.security.enabled", "false");
}
```

```java
// Architecture rules
@AnalyzeClasses(packages = "com.shop")
class ArchitectureTest {
  @ArchTest static final ArchRule domainIsPure = noClasses().that().resideInAPackage("..domain..")
      .should().dependOnClassesThat().resideInAnyPackage("..api..", "..infrastructure..", "org.springframework.web..");

  @ArchTest static final ArchRule modulesTalkThroughPorts = noClasses().that().resideInAPackage("com.shop.order..")
      .should().dependOnClassesThat().resideInAPackage("com.shop.inventory.infrastructure..");

  @ArchTest static final ArchRule noFieldInjection = noFields().should().beAnnotatedWith(Autowired.class)
      .allowEmptyShould(true);   // test classes excluded via import option

  @ArchTest static final ArchRule noSynchronizedInServices = noMethods().that().areDeclaredInClassesThat()
      .resideInAPackage("..application..").should().haveModifier(JavaModifier.SYNCHRONIZED);
}
```

## SonarQube quality gate

SonarQube Community Edition is free and runs in the same k3s cluster (or locally with Docker). The gate below is stricter than Sonar’s default “Sonar way”.

| Condition on new code | Threshold |
| --- | --- |
| Bugs | 0 |
| Vulnerabilities | 0 |
| Security hotspots reviewed | 100% |
| Code smells rating | A |
| Coverage | at least 80% |
| Duplicated lines | under 3% |

```properties
# sonar-project.properties
sonar.projectKey=shop
sonar.java.source=21
sonar.exclusions=**/config/**/*Properties.java,**/*Application.java
sonar.coverage.exclusions=**/dto/**,**/*Config.java
sonar.qualitygate.wait=true
```

Code habits that keep Sonar clean throughout this codebase: constructor injection only, no empty catch blocks, no `System.out`, records for DTOs, `Optional` never as a field or parameter, exceptions never swallowed without a log and a reason, secrets only from environment, utility classes final with a private constructor, cognitive complexity per method under 15.

### CI pipeline (GitHub Actions, free)

```yaml
name: ci
on: [push, pull_request]
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
        with: { fetch-depth: 0 }
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: 21, cache: maven }
      - name: Build, unit + integration tests, coverage
        run: ./mvnw -B verify
      - name: Sonar analysis and quality gate
        run: ./mvnw -B sonar:sonar -Dsonar.host.url=${{ secrets.SONAR_HOST_URL }} -Dsonar.token=${{ secrets.SONAR_TOKEN }}
      - name: Build and push image
        if: github.ref == 'refs/heads/main'
        run: |
          echo ${{ secrets.GITHUB_TOKEN }} | docker login ghcr.io -u ${{ github.actor }} --password-stdin
          docker build -t ghcr.io/${{ github.repository }}/shop-api:${{ github.sha }} .
          docker push ghcr.io/${{ github.repository }}/shop-api:${{ github.sha }}
```

A red quality gate fails the pipeline, so nothing that breaks the gate can reach the VPS.

## What this does and does not guarantee

Guaranteed by tests and constraints: no overselling, no duplicate orders, no double-processed webhooks, no wrong-amount payments accepted, no lost events. Measured by k6: the 5,000-user target on the actual VPS. Not guaranteeable by anyone: zero bugs. The pipeline makes bugs much less likely to ship, and the metrics and alerts make the ones that slip through visible within minutes.

## Live updates and notifications (reactive, Server-Sent Events)

The one place reactive code pays off: thousands of browser connections that stay open and mostly wait. A separate small service, `shop-realtime`, built on Spring WebFlux, holds the SSE connections. It has no database and no transactions; it only relays events. The main app stays Spring MVC.

Why a separate service: with both starters on one classpath Spring Boot picks MVC, and keeping 5,000+ idle connections off the main app means they never compete with checkout for memory or pods.

### Streams

| Stream | Endpoint | Who receives | Event examples |
| --- | --- | --- | --- |
| Product stock | `GET /live/products/{productId}` | anyone on the product page | variant 5002 → LOW\_STOCK, variant 5003 → OUT\_OF\_STOCK |
| My orders | `GET /live/me/orders` | logged-in owner only | order 88 → PAID → SHIPPED |
| My notifications | `GET /live/me/notifications` | logged-in user only | price drop on wishlist item, payment failed |

### Flow

1. A business change in the main app writes an outbox row in its transaction (already in place).
2. The outbox relay publishes a small message to a Redis channel: `live:product:{id}`, `live:user:{id}`.
3. Every `shop-realtime` pod subscribes reactively to Redis and forwards each message to the browsers connected to that pod.
4. Notifications are also saved in PostgreSQL (by the main app), so a user who was offline sees them on next load; SSE only delivers them instantly.

Redis pub/sub fans out to every pod, so any number of realtime pods works without sticky sessions.

### Publishing from the main app (outbox projector)

```java
public record LiveMessage(String type, String id, Map<String, Object> data, long version) {}

@Component @RequiredArgsConstructor
class LivePublisher implements Projector<DomainEvent> {
  private final StringRedisTemplate redis;
  private final ObjectMapper json;

  @Override
  public void project(DomainEvent e) {
    switch (e) {
      case StockStatusChangedEvent s -> send("live:product:" + s.productId(),
          new LiveMessage("stock", s.variantId().toString(), Map.of("status", s.status()), s.version()));
      case OrderStatusChangedEvent o -> send("live:user:" + o.userId(),
          new LiveMessage("order", o.orderId().toString(), Map.of("status", o.status()), o.version()));
      case NotificationCreatedEvent n -> send("live:user:" + n.userId(),
          new LiveMessage("notification", n.notificationId().toString(), Map.of("title", n.title(), "link", n.link()), n.version()));
      default -> { /* not a live event */ }
    }
  }

  private void send(String channel, LiveMessage m) {
    try { redis.convertAndSend(channel, json.writeValueAsString(m)); }
    catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }   // outbox retries
  }
}
```

`StockStatusChangedEvent` is emitted only when a variant crosses a status boundary (IN\_STOCK → LOW\_STOCK → OUT\_OF\_STOCK), not on every unit sold, so a flash sale does not flood browsers.

### shop-realtime: WebFlux SSE service

```java
@SpringBootApplication
public class RealtimeApplication { public static void main(String[] a) { SpringApplication.run(RealtimeApplication.class, a); } }

/** One Redis subscription per channel per pod, shared by every browser on that channel. */
@Component @RequiredArgsConstructor
class LiveHub {
  private final ReactiveRedisMessageListenerContainer redis;
  private final Map<String, Flux<String>> shared = new ConcurrentHashMap<>();

  Flux<String> channel(String name) {
    return shared.computeIfAbsent(name, n -> redis.receive(ChannelTopic.of(n))
        .map(ReactiveSubscription.Message::getMessage)
        .doFinally(sig -> shared.remove(n))                  // last listener gone -> unsubscribe
        .publish()
        .refCount(1, Duration.ofSeconds(5)));                // brief grace for reconnects
  }
}

@RestController @RequestMapping("/live") @RequiredArgsConstructor
class LiveController {
  private static final Duration HEARTBEAT = Duration.ofSeconds(20);
  private final LiveHub hub;
  private final TokenVerifier tokens;      // same JWT key as the main app, verify-only

  @GetMapping(value = "/products/{productId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  Flux<ServerSentEvent<String>> product(@PathVariable long productId) {
    return stream(hub.channel("live:product:" + productId));
  }

  @GetMapping(value = "/me/{kind:orders|notifications}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  Flux<ServerSentEvent<String>> mine(@PathVariable String kind, @CookieValue("live_ticket") String ticket) {
    long userId = tokens.verifyLiveTicket(ticket)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    String type = kind.equals("orders") ? "\"type\":\"order\"" : "\"type\":\"notification\"";
    return stream(hub.channel("live:user:" + userId).filter(m -> m.contains(type)));
  }

  private Flux<ServerSentEvent<String>> stream(Flux<String> source) {
    Flux<ServerSentEvent<String>> events = source
        .onBackpressureLatest()                                  // slow client gets newest, never blocks others
        .map(m -> ServerSentEvent.builder(m).event("update").build());
    Flux<ServerSentEvent<String>> heartbeat = Flux.interval(HEARTBEAT)
        .map(i -> ServerSentEvent.<String>builder().comment("ping").build());   // keeps proxies from closing
    return Flux.merge(events, heartbeat)
        .timeout(Duration.ofMinutes(30), Flux.empty());          // browser reconnects automatically
  }
}
```

Authentication: browsers’ `EventSource` cannot send an `Authorization` header. The main app’s `POST /api/live/ticket` returns a 2-minute, single-purpose JWT in an `HttpOnly; Secure; SameSite=Strict` cookie named `live_ticket`, scoped to `/live`. The realtime service only verifies it. A product stream needs no login.

```yaml
# shop-realtime application.yml
spring:
  main.web-application-type: reactive
  data.redis: { host: redis.shop.svc.cluster.local, password: ${REDIS_PASSWORD} }
server:
  netty:
    idle-timeout: 0               # SSE connections are long-lived on purpose
management:
  endpoints.web.exposure.include: health,prometheus
```

```xml
<!-- shop-realtime pom: only what it needs -->
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-webflux</artifactId></dependency>
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-redis-reactive</artifactId></dependency>
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-actuator</artifactId></dependency>
<dependency><groupId>io.jsonwebtoken</groupId><artifactId>jjwt-api</artifactId><version>0.12.6</version></dependency>
```

### Frontend

```tsx
// Live stock on the product page: patch variant status in place
useEffect(() => {
  const es = new EventSource(`/live/products/${page.id}`);
  es.addEventListener("update", (e) => {
    const msg = JSON.parse((e as MessageEvent).data);
    if (msg.type === "stock") setStock(prev => ({ ...prev, [msg.id]: msg.data.status }));
  });
  return () => es.close();     // close on unmount, or connections leak
}, [page.id]);

// Notifications: one connection for the whole app, opened after login
useEffect(() => {
  if (!user) return;
  let es: EventSource | undefined;
  fetch("/api/live/ticket", { method: "POST", credentials: "include" }).then(() => {
    es = new EventSource("/live/me/notifications", { withCredentials: true });
    es.addEventListener("update", (e) => toast(JSON.parse((e as MessageEvent).data).data.title));
    es.onerror = () => { es?.close(); setTimeout(reconnect, 3000); };   // ticket may have expired: get a new one
  });
  return () => es?.close();
}, [user]);
```

The variant picker reads from this live `stock` map, so a size that sells out greys itself while the customer is looking at it. Checkout still does the real check.

### Deployment

```yaml
apiVersion: apps/v1
kind: Deployment
metadata: { name: shop-realtime, namespace: shop }
spec:
  replicas: 2
  selector: { matchLabels: { app: shop-realtime } }
  template:
    metadata: { labels: { app: shop-realtime } }
    spec:
      containers:
        - name: realtime
          image: ghcr.io/<your-user>/shop-realtime:1.0.0
          envFrom: [{ secretRef: { name: shop-secrets } }]
          ports: [{ containerPort: 8080 }]
          resources: { requests: { cpu: 100m, memory: 256Mi }, limits: { memory: 384Mi } }   # ~10k idle SSE conns
          readinessProbe: { httpGet: { path: /actuator/health/readiness, port: 8080 } }
---
# Traefik route: /live/* goes to shop-realtime, no response buffering, long timeouts
apiVersion: traefik.io/v1alpha1
kind: IngressRoute
metadata: { name: shop-live, namespace: shop }
spec:
  entryPoints: [websecure]
  routes:
    - match: Host(`api.yourdomain.com`) && PathPrefix(`/live`)
      kind: Rule
      services: [{ name: shop-realtime, port: 80 }]
  tls: { secretName: shop-tls }
```

Traefik’s `websecure` entry point needs `respondingTimeouts.readTimeout` and `idleTimeout` raised above 30 minutes in the k3s Traefik HelmChartConfig, or proxies will cut streams early. The HPA for `shop-realtime` scales on memory, since idle connections cost memory, not CPU.

Load test addition: a k6 scenario opening 5,000 SSE connections for 15 minutes while the checkout scenario runs, with a check that stock updates arrive within 1 s.

# Frontend (React with Next.js)

## Stack and principles

Next.js 15 (App Router) with React 19 and TypeScript in strict mode. Product and category pages render on the server, so they load fast and are indexed by search engines; cart, checkout and account are client-side. The same rules as the backend apply: feature modules, one direction of dependencies, SOLID, typed contracts, one error model, no business logic in components.

| Concern | Choice | Why |
| --- | --- | --- |
| Framework | Next.js 15 App Router | server rendering + streaming for SEO and speed |
| Server data | TanStack Query 5 | caching, retries, dedupe, optimistic updates |
| Client state | Zustand (small slices) | cart drawer, UI state only; server data never stored here |
| Forms | React Hook Form + Zod | one schema for validation and types |
| Styling | Tailwind CSS + Radix UI primitives | accessible components, no runtime CSS cost |
| API types | generated from the backend OpenAPI spec | frontend and backend can never drift apart |
| Testing | Vitest + Testing Library, Playwright, MSW | unit, component, end-to-end |
| Quality | ESLint (strict), Prettier, SonarQube, Lighthouse CI | same gate idea as the backend |

## Folder structure

Feature-first, mirroring the backend modules. A feature exposes only its `index.ts`; other features import from there, never from its internals (enforced by ESLint `import/no-internal-modules` and `eslint-plugin-boundaries`).

```
web/
├── app/                              (routes only: thin, compose features)
│   ├── layout.tsx                    (providers, header, fonts)
│   ├── page.tsx                      (home)
│   ├── (shop)/c/[category]/page.tsx  (category listing, server-rendered)
│   ├── (shop)/p/[slug]/page.tsx      (product page, server-rendered)
│   ├── (shop)/search/page.tsx
│   ├── cart/page.tsx
│   ├── checkout/page.tsx
│   ├── account/orders/page.tsx
│   ├── (auth)/login/page.tsx, register/page.tsx
│   ├── api/auth/[action]/route.ts    (BFF: sets HttpOnly cookies)
│   ├── error.tsx, not-found.tsx, loading.tsx
├── src/
│   ├── shared/
│   │   ├── api/          (http client, ApiError, generated types, query keys)
│   │   ├── config/       (env parsing with Zod)
│   │   ├── ui/           (Button, Input, Skeleton, Toast: design system)
│   │   ├── lib/          (money, format, url, debounce: pure helpers)
│   │   └── hooks/        (useDebounce, useMediaQuery)
│   ├── features/
│   │   ├── auth/         (api/, hooks/, components/, schema.ts, index.ts)
│   │   ├── catalog/      (product list, product page, variant picker)
│   │   ├── search/
│   │   ├── cart/
│   │   ├── checkout/
│   │   ├── orders/
│   │   ├── payments/     (gateway strategies, like the backend)
│   │   └── live/         (SSE client: stock, orders, notifications)
│   └── providers/        (QueryProvider, ThemeProvider, LiveProvider)
├── tests/e2e/            (Playwright)
└── openapi/              (backend spec, regenerated in CI)
```

Inside a feature: `api/` talks to the backend, `hooks/` wraps it in TanStack Query, `components/` renders. Components never call `fetch` directly (Dependency Inversion: they depend on hooks, hooks on the API layer).

## Environment config, validated at startup

```ts
// src/shared/config/env.ts
import { z } from "zod";

const schema = z.object({
  NEXT_PUBLIC_API_URL: z.string().url(),
  NEXT_PUBLIC_LIVE_URL: z.string().url(),
  NEXT_PUBLIC_RAZORPAY_KEY: z.string().min(1),
  API_INTERNAL_URL: z.string().url().optional(),   // server-side calls inside the cluster
});

export const env = schema.parse({
  NEXT_PUBLIC_API_URL: process.env.NEXT_PUBLIC_API_URL,
  NEXT_PUBLIC_LIVE_URL: process.env.NEXT_PUBLIC_LIVE_URL,
  NEXT_PUBLIC_RAZORPAY_KEY: process.env.NEXT_PUBLIC_RAZORPAY_KEY,
  API_INTERNAL_URL: process.env.API_INTERNAL_URL,
});   // a missing variable fails the build, not a customer's page
```

## API client and global error handling

One HTTP client for the whole app, matching the backend’s `ErrorResponse`. Every failure becomes a typed `ApiError` with the backend `code`, so the UI reacts to codes (`INSUFFICIENT_STOCK`, `CONCURRENT_MODIFICATION`) instead of parsing messages.

```ts
// src/shared/api/errors.ts
export type ErrorCode =
  | "VALIDATION_FAILED" | "UNAUTHORIZED" | "FORBIDDEN" | "RESOURCE_NOT_FOUND"
  | "DUPLICATE_RESOURCE" | "CONCURRENT_MODIFICATION" | "INSUFFICIENT_STOCK"
  | "BUSINESS_RULE_VIOLATION" | "PAYMENT_FAILED" | "INTERNAL_ERROR" | "NETWORK_ERROR" | "TIMEOUT";

export interface FieldError { field: string; message: string }

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: ErrorCode,
    message: string,
    readonly fieldErrors: FieldError[] = [],
    readonly details: Record<string, unknown> = {},
    readonly traceId?: string,
  ) { super(message); this.name = "ApiError"; }

  get retryable(): boolean {
    return this.status >= 500 || this.code === "CONCURRENT_MODIFICATION" || this.code === "NETWORK_ERROR" || this.code === "TIMEOUT";
  }
}
```

```ts
// src/shared/api/http.ts
import { env } from "@/shared/config/env";
import { ApiError, type ErrorCode } from "./errors";

type Options = Omit<RequestInit, "body"> & {
  body?: unknown;
  timeoutMs?: number;
  idempotencyKey?: string;
  next?: { revalidate?: number; tags?: string[] };   // Next.js server cache hints
};

const DEFAULT_TIMEOUT = 10_000;

export async function http<T>(path: string, opts: Options = {}): Promise<T> {
  const { body, timeoutMs = DEFAULT_TIMEOUT, idempotencyKey, headers, ...rest } = opts;
  const base = typeof window === "undefined" ? (env.API_INTERNAL_URL ?? env.NEXT_PUBLIC_API_URL) : env.NEXT_PUBLIC_API_URL;
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);

  try {
    const res = await fetch(`${base}${path}`, {
      ...rest,
      credentials: "include",                         // HttpOnly auth cookie travels automatically
      signal: opts.signal ?? controller.signal,
      headers: {
        Accept: "application/json",
        ...(body !== undefined && { "Content-Type": "application/json" }),
        ...(idempotencyKey && { "Idempotency-Key": idempotencyKey }),
        ...headers,
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });

    if (res.status === 204) return undefined as T;
    const payload = await res.json().catch(() => null);
    if (!res.ok) throw toApiError(res.status, payload);
    return (payload?.data ?? payload) as T;           // unwrap ApiResponse<T>
  } catch (e) {
    if (e instanceof ApiError) throw e;
    if (e instanceof DOMException && e.name === "AbortError") throw new ApiError(0, "TIMEOUT", "The request took too long");
    throw new ApiError(0, "NETWORK_ERROR", "Check your internet connection");
  } finally {
    clearTimeout(timer);
  }
}

function toApiError(status: number, p: any): ApiError {
  const code: ErrorCode = p?.code ?? (status === 401 ? "UNAUTHORIZED" : "INTERNAL_ERROR");
  return new ApiError(status, code, p?.message ?? "Something went wrong", p?.fieldErrors ?? [], p?.details ?? {}, p?.traceId);
}
```

```tsx
// src/providers/QueryProvider.tsx: global handling for every query and mutation
"use client";
import { QueryClient, QueryClientProvider, QueryCache, MutationCache } from "@tanstack/react-query";
import { useState, type ReactNode } from "react";
import { ApiError } from "@/shared/api/errors";
import { toast } from "@/shared/ui/toast";

function handleGlobal(error: unknown) {
  if (!(error instanceof ApiError)) return toast.error("Something went wrong");
  if (error.code === "UNAUTHORIZED") { window.location.assign(`/login?next=${encodeURIComponent(location.pathname)}`); return; }
  if (error.code === "VALIDATION_FAILED") return;     // forms show field errors themselves
  toast.error(error.message, { description: error.traceId ? `Ref: ${error.traceId}` : undefined });
}

export function QueryProvider({ children }: { children: ReactNode }) {
  const [client] = useState(() => new QueryClient({
    queryCache: new QueryCache({ onError: handleGlobal }),
    mutationCache: new MutationCache({ onError: (e, _v, _c, m) => { if (!m.options.onError) handleGlobal(e); } }),
    defaultOptions: {
      queries: {
        staleTime: 30_000,
        gcTime: 5 * 60_000,
        refetchOnWindowFocus: false,
        retry: (count, e) => e instanceof ApiError && e.retryable && count < 2,
        retryDelay: (n) => Math.min(1000 * 2 ** n, 4000),
      },
      mutations: { retry: false },                     // never auto-retry a write; idempotency keys handle manual retries
    },
  }));
  return <QueryClientProvider client={client}>{children}</QueryClientProvider>;
}
```

```tsx
// app/error.tsx: route-level error boundary, never shows a stack trace
"use client";
export default function Error({ error, reset }: { error: Error & { digest?: string }; reset: () => void }) {
  return (
    <main role="alert" className="mx-auto max-w-md p-8 text-center">
      <h1 className="text-xl font-semibold">Something went wrong</h1>
      <p className="mt-2 text-sm text-gray-600">Please try again. Ref: {error.digest}</p>
      <button className="btn-primary mt-6" onClick={reset}>Try again</button>
    </main>
  );
}
```

## Authentication without tokens in JavaScript

The JWT never touches `localStorage` (readable by any injected script). A thin Next.js route handler (backend-for-frontend) calls the Spring login endpoint and stores the token in an `HttpOnly; Secure; SameSite=Lax` cookie. The backend’s `JwtAuthFilter` also reads that cookie, and a CSRF token header is required on writes.

```ts
// app/api/auth/[action]/route.ts
import { NextResponse, type NextRequest } from "next/server";
import { env } from "@/shared/config/env";

const COOKIE = { httpOnly: true, secure: true, sameSite: "lax" as const, path: "/", maxAge: 60 * 60 };

export async function POST(req: NextRequest, { params }: { params: Promise<{ action: string }> }) {
  const { action } = await params;
  if (action === "logout") {
    const res = NextResponse.json({ ok: true });
    res.cookies.delete("access_token");
    return res;
  }
  if (action !== "login" && action !== "register") return NextResponse.json({ code: "RESOURCE_NOT_FOUND" }, { status: 404 });

  const upstream = await fetch(`${env.API_INTERNAL_URL ?? env.NEXT_PUBLIC_API_URL}/api/auth/${action}`, {
    method: "POST", headers: { "Content-Type": "application/json" }, body: await req.text(),
  });
  const payload = await upstream.json();
  if (!upstream.ok) return NextResponse.json(payload, { status: upstream.status });

  const res = NextResponse.json({ ok: true });
  res.cookies.set("access_token", payload.data.accessToken, COOKIE);
  return res;
}
```

```ts
// middleware.ts: protect account pages before they render
import { NextResponse, type NextRequest } from "next/server";
const PROTECTED = ["/account", "/checkout"];
export function middleware(req: NextRequest) {
  if (PROTECTED.some(p => req.nextUrl.pathname.startsWith(p)) && !req.cookies.has("access_token")) {
    const url = new URL("/login", req.url);
    url.searchParams.set("next", req.nextUrl.pathname);
    return NextResponse.redirect(url);
  }
  return NextResponse.next();
}
export const config = { matcher: ["/account/:path*", "/checkout/:path*"] };
```

```tsx
// src/features/auth/components/LoginForm.tsx: one Zod schema for types and validation
"use client";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { useRouter, useSearchParams } from "next/navigation";
import { useLogin } from "../hooks/useLogin";
import { safeRedirect } from "@/shared/lib/url";

const schema = z.object({ email: z.string().email("Enter a valid email"), password: z.string().min(8, "At least 8 characters") });
type Values = z.infer<typeof schema>;

export function LoginForm() {
  const router = useRouter();
  const next = safeRedirect(useSearchParams().get("next"));   // blocks open redirects to other sites
  const { register, handleSubmit, formState: { errors, isSubmitting }, setError } = useForm<Values>({ resolver: zodResolver(schema) });
  const login = useLogin();

  const onSubmit = handleSubmit(async (v) => {
    try { await login.mutateAsync(v); router.replace(next); }
    catch { setError("root", { message: "Email or password is incorrect" }); }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="space-y-4">
      <Field label="Email" error={errors.email?.message}><input type="email" autoComplete="email" {...register("email")} /></Field>
      <Field label="Password" error={errors.password?.message}><input type="password" autoComplete="current-password" {...register("password")} /></Field>
      {errors.root && <p role="alert" className="text-sm text-red-600">{errors.root.message}</p>}
      <button className="btn-primary w-full" disabled={isSubmitting}>{isSubmitting ? "Signing in…" : "Sign in"}</button>
    </form>
  );
}
```

## Catalog: server-rendered pages

Product and category pages are React Server Components. The server fetches data, streams HTML, and only the interactive parts (variant picker, add to cart) ship JavaScript. Pages are cached with Incremental Static Regeneration and refreshed on demand when the backend publishes `ProductChangedEvent`.

```ts
// src/features/catalog/api/catalog.api.ts
import { http } from "@/shared/api/http";
import type { ProductPage, ProductCard, Page } from "@/shared/api/types";   // generated from OpenAPI

export const catalogApi = {
  productPage: (slug: string) =>
    http<ProductPage>(`/api/products/${encodeURIComponent(slug)}`, { next: { revalidate: 600, tags: [`product:${slug}`] } }),
  list: (p: { category?: string; page: number; size: number; sort?: string }) =>
    http<Page<ProductCard>>(`/api/products?${new URLSearchParams(clean(p))}`, { next: { revalidate: 60, tags: ["products"] } }),
  stock: (productId: number) =>
    http<Record<string, StockStatus>>(`/api/products/${productId}/stock`, { cache: "no-store" }),   // always live
};
```

```tsx
// app/(shop)/p/[slug]/page.tsx
import { notFound } from "next/navigation";
import { Suspense } from "react";
import type { Metadata } from "next";
import { catalogApi, ProductGallery, ProductInfo, VariantSelector, StockAwareBuyBox } from "@/features/catalog";
import { ApiError } from "@/shared/api/errors";

type Props = { params: Promise<{ slug: string }>; searchParams: Promise<{ variant?: string }> };

async function load(slug: string) {
  try { return await catalogApi.productPage(slug); }
  catch (e) { if (e instanceof ApiError && e.code === "RESOURCE_NOT_FOUND") notFound(); throw e; }
}

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const p = await load((await params).slug);         // deduped with the page fetch
  return {
    title: `${p.name} | Shop`,
    description: p.content?.description?.slice(0, 155),
    alternates: { canonical: `/p/${p.slug}` },
    openGraph: { images: firstImages(p).slice(0, 1) },
  };
}

export default async function ProductPageRoute({ params, searchParams }: Props) {
  const [{ slug }, { variant }] = await Promise.all([params, searchParams]);
  const page = await load(slug);
  const initialVariantId = Number(variant) || page.defaultVariantId;

  return (
    <main className="mx-auto grid max-w-6xl gap-8 p-4 md:grid-cols-2">
      <ProductGallery page={page} />
      <section>
        <ProductInfo page={page} />
        {/* Client island: picker + live stock + add to cart */}
        <StockAwareBuyBox page={page} initialVariantId={initialVariantId} />
      </section>
      <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: productJsonLd(page) }} />
    </main>
  );
}
```

`productJsonLd` escapes `<` as `\u003c`, so product text can never break out of the script tag.

```ts
// app/api/revalidate/route.ts: backend calls this after ProductChangedEvent (HMAC-signed)
import { revalidateTag } from "next/cache";
export async function POST(req: Request) {
  const body = await req.text();
  if (!verifyHmac(body, req.headers.get("x-signature"))) return new Response(null, { status: 401 });
  const { slug } = JSON.parse(body) as { slug: string };
  revalidateTag(`product:${slug}`);
  revalidateTag("products");
  return Response.json({ revalidated: true });
}
```

## Variant picker with live stock

The pure selection logic lives in a hook with no React rendering, so it is unit-tested directly. Live stock from SSE overrides the server-rendered status.

```ts
// src/features/catalog/lib/variantMatrix.ts: pure functions, 100% unit-tested
export type Selection = Record<number, number>;   // optionId -> valueId

export function findVariant(page: ProductPage, sel: Selection) {
  const ids = Object.values(sel);
  return page.variants.find(v => v.optionValueIds.length === ids.length && ids.every(id => v.optionValueIds.includes(id)));
}

export function isValueAvailable(page: ProductPage, sel: Selection, optionId: number, valueId: number, stock: StockMap) {
  return page.variants.some(v =>
    (stock[v.id] ?? v.stock) !== "OUT_OF_STOCK" &&
    v.optionValueIds.includes(valueId) &&
    Object.entries(sel).every(([o, val]) => Number(o) === optionId || v.optionValueIds.includes(val)));
}

export function selectionFor(page: ProductPage, variantId: number): Selection {
  const v = page.variants.find(x => x.id === variantId) ?? page.variants[0];
  return Object.fromEntries(page.options.map(o => [o.id, o.values.find(val => v.optionValueIds.includes(val.id))!.id]));
}
```

```tsx
// src/features/catalog/components/StockAwareBuyBox.tsx
"use client";
import { useCallback, useMemo, useState, memo } from "react";
import { useRouter, usePathname } from "next/navigation";
import { useLiveStock } from "@/features/live";
import { useAddToCart } from "@/features/cart";
import { formatMoney } from "@/shared/lib/money";
import { findVariant, isValueAvailable, selectionFor } from "../lib/variantMatrix";

export function StockAwareBuyBox({ page, initialVariantId }: { page: ProductPage; initialVariantId: number }) {
  const router = useRouter();
  const pathname = usePathname();
  const [sel, setSel] = useState(() => selectionFor(page, initialVariantId));
  const stock = useLiveStock(page.id);                       // SSE: { [variantId]: status }
  const variant = useMemo(() => findVariant(page, sel), [page, sel]);
  const status = variant ? (stock[variant.id] ?? variant.stock) : "OUT_OF_STOCK";
  const add = useAddToCart();

  const choose = useCallback((optionId: number, valueId: number) => {
    setSel(prev => {
      const next = { ...prev, [optionId]: valueId };
      const v = findVariant(page, next);
      if (v) router.replace(`${pathname}?variant=${v.id}`, { scroll: false });   // shareable URL, no reload
      return next;
    });
  }, [page, pathname, router]);

  return (
    <div className="mt-6 space-y-5">
      {page.options.map(opt => (
        <OptionGroup key={opt.id} option={opt} selected={sel[opt.id]}
          isAvailable={(valueId) => isValueAvailable(page, sel, opt.id, valueId, stock)} onChoose={choose} />
      ))}

      <div aria-live="polite">
        {variant
          ? <Price price={variant.price} mrp={variant.mrp} />
          : <p className="text-sm text-gray-600">This combination is not available</p>}
        {status === "LOW_STOCK" && <p className="text-sm text-amber-700">Only a few left</p>}
      </div>

      <button className="btn-primary w-full"
        disabled={!variant || status === "OUT_OF_STOCK" || add.isPending}
        onClick={() => variant && add.mutate({ variantId: variant.id, quantity: 1 })}>
        {status === "OUT_OF_STOCK" ? "Sold out" : add.isPending ? "Adding…" : "Add to cart"}
      </button>
    </div>
  );
}

const OptionGroup = memo(function OptionGroup({ option, selected, isAvailable, onChoose }: {
  option: ProductPage["options"][number]; selected: number;
  isAvailable: (valueId: number) => boolean; onChoose: (optionId: number, valueId: number) => void;
}) {
  return (
    <fieldset>
      <legend className="mb-2 text-sm font-medium">{option.name}</legend>
      <div role="radiogroup" className="flex flex-wrap gap-2">
        {option.values.map(val => {
          const available = isAvailable(val.id);
          return (
            <button key={val.id} type="button" role="radio" aria-checked={selected === val.id}
              aria-label={`${option.name} ${val.value}${available ? "" : ", sold out"}`}
              disabled={!available} onClick={() => onChoose(option.id, val.id)}
              className="chip aria-checked:ring-2 disabled:opacity-40 disabled:line-through"
              style={val.swatch ? { backgroundColor: val.swatch } : undefined}>
              {val.swatch ? <span className="sr-only">{val.value}</span> : val.value}
            </button>
          );
        })}
      </div>
    </fieldset>
  );
});
```

## Live updates client (SSE)

One connection per stream, shared by every component through a provider. Reconnects with backoff, and pauses while the tab is hidden to save the server’s connections.

```ts
// src/features/live/sse.ts
export function connect(url: string, onMessage: (m: LiveMessage) => void, withCredentials = false) {
  let es: EventSource | null = null;
  let attempt = 0;
  let stopped = false;
  let timer: ReturnType<typeof setTimeout> | undefined;

  const open = () => {
    if (stopped || document.hidden) return;
    es = new EventSource(url, { withCredentials });
    es.addEventListener("update", (e) => { attempt = 0; onMessage(JSON.parse((e as MessageEvent).data)); });
    es.onerror = () => {
      es?.close();
      const delay = Math.min(30_000, 1000 * 2 ** attempt++) + Math.random() * 500;   // jitter avoids reconnect storms
      timer = setTimeout(open, delay);
    };
  };
  const onVisibility = () => { if (document.hidden) es?.close(); else open(); };

  document.addEventListener("visibilitychange", onVisibility);
  open();
  return () => { stopped = true; clearTimeout(timer); es?.close(); document.removeEventListener("visibilitychange", onVisibility); };
}

// src/features/live/useLiveStock.ts
export function useLiveStock(productId: number): StockMap {
  const [stock, setStock] = useState<StockMap>({});
  useEffect(() => connect(`${env.NEXT_PUBLIC_LIVE_URL}/live/products/${productId}`, (m) => {
    if (m.type === "stock") setStock(prev => (prev[m.id] === m.data.status ? prev : { ...prev, [m.id]: m.data.status }));
  }), [productId]);
  return stock;
}
```

Order status pushes also update TanStack Query’s cache directly (`queryClient.setQueryData(["orders", id], …)`), so every open screen shows the new status without refetching.

## Cart: optimistic and conflict-safe

The cart is server state (Redis-backed in the backend), read and written through TanStack Query. Adding an item updates the UI instantly, then rolls back if the server says no.

```ts
// src/features/cart/hooks/useCart.ts
export const cartKeys = { all: ["cart"] as const };

export function useCart() {
  return useQuery({ queryKey: cartKeys.all, queryFn: cartApi.get, staleTime: 10_000 });
}

export function useAddToCart() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: cartApi.addItem,
    onMutate: async (item) => {
      await qc.cancelQueries({ queryKey: cartKeys.all });
      const previous = qc.getQueryData<Cart>(cartKeys.all);
      qc.setQueryData<Cart>(cartKeys.all, (c) => c && addLineOptimistic(c, item));
      return { previous };
    },
    onError: (err, _item, ctx) => {
      qc.setQueryData(cartKeys.all, ctx?.previous);                    // roll back
      if (err instanceof ApiError && err.code === "INSUFFICIENT_STOCK") toast.error("Sorry, that just sold out");
      else toast.error("Could not add to cart");
    },
    onSuccess: () => toast.success("Added to cart"),
    onSettled: () => qc.invalidateQueries({ queryKey: cartKeys.all }),
  });
}
```

Quantity changes are debounced (300 ms) so tapping “+” five times sends one request, and each update sends the cart `version`; a `CONCURRENT_MODIFICATION` reply (cart changed in another tab) refetches and reapplies.

## Checkout: exactly-once order placement

The idempotency key is created once per checkout attempt and kept in `sessionStorage`, so a double-click, a refresh or a network retry all reuse it, and the backend returns the same order instead of creating two.

```ts
// src/features/checkout/hooks/usePlaceOrder.ts
export function usePlaceOrder() {
  const keyRef = useRef<string>(getOrCreateKey());
  const qc = useQueryClient();

  return useMutation({
    mutationKey: ["place-order"],
    mutationFn: () => checkoutApi.placeOrder(keyRef.current),     // header Idempotency-Key
    onSuccess: (order) => {
      qc.setQueryData(["orders", order.id], order);
      qc.setQueryData(cartKeys.all, emptyCart());
    },
    onError: (e) => {
      if (e instanceof ApiError && !e.retryable) { clearKey(); keyRef.current = getOrCreateKey(); }   // new attempt, new key
    },
  });
}

function getOrCreateKey() {
  const k = sessionStorage.getItem("checkout-key") ?? crypto.randomUUID();
  sessionStorage.setItem("checkout-key", k);
  return k;
}
const clearKey = () => sessionStorage.removeItem("checkout-key");
```

```ts
// src/features/payments: Strategy, same idea as the backend gateways
export interface PaymentStrategy {
  readonly method: "RAZORPAY" | "STRIPE" | "COD";
  pay(order: OrderResponse, intent: PaymentIntent): Promise<PaymentOutcome>;
}

const strategies: Record<PaymentStrategy["method"], () => Promise<PaymentStrategy>> = {
  RAZORPAY: () => import("./razorpay").then(m => m.razorpayStrategy),   // SDK loaded only when chosen
  STRIPE:   () => import("./stripe").then(m => m.stripeStrategy),
  COD:      () => import("./cod").then(m => m.codStrategy),
};
export const paymentStrategy = (m: PaymentStrategy["method"]) => strategies[m]();
```

After payment, the page does not trust the browser’s “success” callback. It shows “Confirming payment…” and waits for the order’s PAID status, which arrives through the live orders stream (with a polling fallback every 3 s for 60 s). Only the backend webhook can mark an order paid.

## Backend change for cookie auth and CSRF

The frontend keeps the JWT in an HttpOnly cookie, so the Spring filter reads the cookie as well as the header, and writes require a CSRF token (double-submit cookie, which Spring Security supports out of the box).

```java
// JwtAuthFilter: header first (mobile apps, tests), then cookie (browser)
private Optional<String> extractToken(HttpServletRequest req) {
  String h = req.getHeader(HttpHeaders.AUTHORIZATION);
  if (h != null && h.startsWith("Bearer ")) return Optional.of(h.substring(7));
  return Optional.ofNullable(WebUtils.getCookie(req, "access_token")).map(Cookie::getValue);
}

// SecurityConfig: CSRF on for cookie-authenticated browser writes
.csrf(c -> c
    .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())          // XSRF-TOKEN cookie
    .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler())
    .ignoringRequestMatchers("/api/auth/**", "/api/payments/webhooks/**"))      // webhooks use HMAC instead
.cors(c -> c.configurationSource(corsFrom("https://shop.yourdomain.com")))       // exact origin, credentials allowed
```

The frontend `http` client copies the `XSRF-TOKEN` cookie into an `X-XSRF-TOKEN` header on every non-GET request.

## Performance

Targets (Lighthouse CI fails the build below them): LCP under 2.5 s, INP under 200 ms, CLS under 0.1, first-load JS under 150 KB gzipped on the product page.

1. **Server first.** Pages are Server Components; only interactive islands are `"use client"`. The product page ships the variant picker and buy box, not the whole page.
2. **Images.** `next/image` with explicit sizes, AVIF/WebP, `priority` only on the first product image, lazy for the rest. Image CDN: a free Cloudflare plan in front of the VPS.
3. **Code splitting.** Payment SDKs, reviews and recommendations load with `dynamic(() => import(...))` when needed.
4. **Streaming.** Slow sections (recommendations) sit in `<Suspense>` with skeletons, so the main content shows first.
5. **Caching.** ISR for product and category pages (revalidated by tag on product change), TanStack Query for client data, stock always live.
6. **Lists.** Category pages over 100 items use `@tanstack/react-virtual`; search input is debounced 250 ms and cancels the previous request through `AbortController`.
7. **Re-renders.** `memo` only on proven hot components (option chips, product cards in long lists), selectors on Zustand stores, stable callbacks; checked with the React Profiler, not guessed.
8. **Fonts.** `next/font` self-hosts and preloads, no layout shift.
9. **Prefetch.** `<Link>` prefetches product pages on hover in viewport; checkout is never prefetched.

```ts
// next.config.ts
import type { NextConfig } from "next";

const securityHeaders = [
  { key: "Content-Security-Policy", value: [
      "default-src 'self'",
      "script-src 'self' 'unsafe-inline' https://checkout.razorpay.com",   // nonce-based CSP via middleware once stable
      "img-src 'self' data: https://images.yourdomain.com",
      "connect-src 'self' https://api.yourdomain.com https://lumberjack.razorpay.com",
      "frame-src https://api.razorpay.com",
      "frame-ancestors 'none'",
    ].join("; ") },
  { key: "Strict-Transport-Security", value: "max-age=63072000; includeSubDomains; preload" },
  { key: "X-Content-Type-Options", value: "nosniff" },
  { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
  { key: "Permissions-Policy", value: "camera=(), microphone=(), geolocation=()" },
];

const config: NextConfig = {
  output: "standalone",                   // small Docker image
  reactStrictMode: true,
  poweredByHeader: false,
  images: { formats: ["image/avif", "image/webp"], remotePatterns: [{ protocol: "https", hostname: "images.yourdomain.com" }] },
  experimental: { optimizePackageImports: ["@radix-ui/react-icons", "date-fns"] },
  async headers() { return [{ source: "/:path*", headers: securityHeaders }]; },
};
export default config;
```

## Code quality rules

```js
// eslint.config.mjs (flat config)
import next from "@next/eslint-plugin-next";
import ts from "typescript-eslint";
import boundaries from "eslint-plugin-boundaries";
import sonarjs from "eslint-plugin-sonarjs";
import jsxA11y from "eslint-plugin-jsx-a11y";

export default ts.config(
  ...ts.configs.strictTypeChecked,
  sonarjs.configs.recommended,
  jsxA11y.flatConfigs.strict,
  {
    plugins: { "@next/next": next, boundaries },
    settings: {
      "boundaries/elements": [
        { type: "app", pattern: "app/*" },
        { type: "feature", pattern: "src/features/*", capture: ["feature"] },
        { type: "shared", pattern: "src/shared/*" },
      ],
    },
    rules: {
      "boundaries/element-types": ["error", { default: "disallow", rules: [
        { from: "app", allow: ["feature", "shared"] },
        { from: "feature", allow: ["shared", ["feature", { feature: "${from.feature}" }]] },   // other features only via index.ts
        { from: "shared", allow: ["shared"] },
      ]}],
      "@typescript-eslint/no-explicit-any": "error",
      "@typescript-eslint/no-floating-promises": "error",
      "react-hooks/exhaustive-deps": "error",
      "no-console": ["error", { allow: ["warn", "error"] }],
      "sonarjs/cognitive-complexity": ["error", 15],
    },
  },
);
```

`tsconfig.json` uses `"strict": true`, `"noUncheckedIndexedAccess": true` and `"exactOptionalPropertyTypes": true`. The `any` in `toApiError` is replaced by a Zod-parsed `ErrorResponse` type, so the lint passes with no exceptions.

## Tests

```ts
// Unit: pure logic, fast
import { describe, it, expect } from "vitest";
import { findVariant, isValueAvailable } from "@/features/catalog/lib/variantMatrix";
import { tshirt } from "@/test/fixtures";   // L/Red, M/Red, L/Blue

describe("variant matrix", () => {
  it("finds L / Blue", () => expect(findVariant(tshirt, { 1: 12, 2: 32 })?.sku).toBe("TS-L-BLUE"));
  it("has no M / Blue", () => expect(findVariant(tshirt, { 1: 11, 2: 32 })).toBeUndefined());
  it("greys out Blue when M is chosen", () => expect(isValueAvailable(tshirt, { 1: 11, 2: 31 }, 2, 32, {})).toBe(false));
  it("respects live sold-out", () =>
    expect(isValueAvailable(tshirt, { 1: 12, 2: 31 }, 2, 32, { 5003: "OUT_OF_STOCK" })).toBe(false));
});
```

```tsx
// Component: behaviour through the UI, backend mocked with MSW
it("rolls back the cart when the item just sold out", async () => {
  server.use(http.post("*/api/cart/items", () =>
    HttpResponse.json({ code: "INSUFFICIENT_STOCK", message: "Only 0 left" }, { status: 422 })));
  render(<StockAwareBuyBox page={tshirt} initialVariantId={5001} />, { wrapper: Providers });
  await userEvent.click(screen.getByRole("button", { name: "Add to cart" }));
  expect(await screen.findByText("Sorry, that just sold out")).toBeVisible();
  expect(screen.getByTestId("cart-count")).toHaveTextContent("0");
});
```

```ts
// E2E: Playwright against the real stack in CI (docker compose)
test("customer buys an L / Blue T-shirt", async ({ page }) => {
  await page.goto("/p/classic-t-shirt");
  await page.getByRole("radio", { name: "Size L" }).click();
  await page.getByRole("radio", { name: "Color Blue" }).click();
  await expect(page).toHaveURL(/variant=5003/);
  await page.getByRole("button", { name: "Add to cart" }).click();
  await page.goto("/checkout");
  await loginAsTestUser(page);
  await page.getByRole("button", { name: "Place order" }).dblclick();   // double-click must not create two orders
  await expect(page.getByText("Order placed")).toBeVisible();
  expect(await countOrdersForTestUser()).toBe(1);
});

test("product page passes accessibility checks", async ({ page }) => {
  await page.goto("/p/classic-t-shirt");
  const results = await new AxeBuilder({ page }).analyze();
  expect(results.violations).toEqual([]);
});
```

Coverage gate: 80% lines on `src/` (Vitest V8 coverage, `lcov` sent to SonarQube).

## CI and deployment

```yaml
# .github/workflows/web.yml
name: web
on: [push, pull_request]
jobs:
  build:
    runs-on: ubuntu-latest
    defaults: { run: { working-directory: web } }
    steps:
      - uses: actions/checkout@v4
      - uses: pnpm/action-setup@v4
      - uses: actions/setup-node@v4
        with: { node-version: 22, cache: pnpm, cache-dependency-path: web/pnpm-lock.yaml }
      - run: pnpm install --frozen-lockfile
      - run: pnpm openapi:check          # fails if generated API types are out of date
      - run: pnpm typecheck && pnpm lint
      - run: pnpm test --coverage
      - run: pnpm build
      - run: pnpm exec playwright install --with-deps && pnpm e2e
      - run: pnpm lhci autorun           # Lighthouse budgets
      - uses: SonarSource/sonarqube-scan-action@v4
        env: { SONAR_TOKEN: "${{ secrets.SONAR_TOKEN }}", SONAR_HOST_URL: "${{ secrets.SONAR_HOST_URL }}" }
```

```dockerfile
# web/Dockerfile
FROM node:22-alpine AS deps
WORKDIR /app
RUN corepack enable
COPY package.json pnpm-lock.yaml ./
RUN pnpm install --frozen-lockfile

FROM node:22-alpine AS build
WORKDIR /app
RUN corepack enable
COPY --from=deps /app/node_modules ./node_modules
COPY . .
RUN pnpm build

FROM node:22-alpine
WORKDIR /app
ENV NODE_ENV=production PORT=3000
RUN addgroup -S app && adduser -S app -G app
COPY --from=build --chown=app:app /app/.next/standalone ./
COPY --from=build --chown=app:app /app/.next/static ./.next/static
COPY --from=build --chown=app:app /app/public ./public
USER app
EXPOSE 3000
CMD ["node", "server.js"]
```

In k3s the web app is a third Deployment (`shop-web`, 2 to 6 pods, HPA on CPU, 256 MB each) behind the same Traefik. Routing: `shop.yourdomain.com` → `shop-web`, `api.yourdomain.com/api` → `shop-api`, `api.yourdomain.com/live` → `shop-realtime`. Server-side fetches from Next.js use `API_INTERNAL_URL=http://shop-api.shop.svc.cluster.local`, so they never leave the cluster.

## Frontend under 5,000 concurrent users

Goal: the frontend is never the bottleneck. Most requests never reach Node at all; the ones that do are cheap.

| Request | Served by | Reaches Node? |
| --- | --- | --- |
| JS, CSS, fonts, images | Cloudflare CDN (free plan), immutable cache 1 year | no |
| Product and category HTML | CDN edge cache of the ISR page, `s-maxage` + `stale-while-revalidate` | about 1 in 100 |
| Home page | static, rebuilt on deploy and every 5 min | rarely |
| Cart, checkout, account | static shell + client calls straight to the Spring API | shell only, cached |
| Live stock, notifications | `shop-realtime` SSE | no |

So at 1,000 requests/s overall, Node renders only a few pages per second; the rest is CDN and the Spring API.

### Rules that keep Node light

1. **No per-user data in server-rendered pages.** Product HTML is identical for everyone, so it caches. Login state, cart count and prices for logged-in offers load on the client after the page shows.
2. **No `cookies()` or `headers()` in shop pages.** Reading them makes a page dynamic and uncachable; ESLint `no-restricted-imports` blocks `next/headers` under `app/(shop)`.
3. **Stock is never in the cached HTML.** It comes from the live API and SSE, so caching pages for minutes is safe.
4. **Revalidate by tag, not by time.** A product change purges exactly its pages through `/api/revalidate` and a Cloudflare purge-by-URL call.
5. **Request deduplication.** On a cache miss, concurrent requests for the same page share one render (Next.js does this for `fetch` within a render; the CDN collapses identical misses).

### Cache headers

```ts
// middleware.ts additions: tell the CDN what it may keep
const SHOP_PAGE = /^\/(p|c)\//;
export function middleware(req: NextRequest) {
  const res = NextResponse.next();
  if (SHOP_PAGE.test(req.nextUrl.pathname) && !req.nextUrl.searchParams.has("preview")) {
    res.headers.set("Cache-Control", "public, s-maxage=300, stale-while-revalidate=86400");
  }
  if (/^\/(account|checkout|cart)/.test(req.nextUrl.pathname)) {
    res.headers.set("Cache-Control", "private, no-store");
  }
  return res;
}
```

The `?variant=` parameter is ignored in the CDN cache key (Cloudflare cache rule), because the HTML is the same for every variant; the client picks the variant from the URL.

### Node itself

- `output: "standalone"` server, 2 to 6 pods, HPA on CPU at 60%.
- `NODE_OPTIONS=--max-old-space-size=192` inside a 256 MB limit, so the process never gets OOM-killed under load.
- ISR cache shared across pods through a Redis cache handler (`@neshca/cache-handler`), so one pod’s render serves all pods and a restart does not empty the cache.
- Health probe on a lightweight `/api/health` route, not a rendered page.

### Browser side stays fast as the shop grows

- Bundle budget enforced in CI with `@next/bundle-analyzer` output checked by `size-limit`: product page first-load JS under 150 KB gzipped, any increase over 5 KB fails the PR.
- Long lists virtualized, images lazy, third-party scripts (`analytics`, chat) loaded with `next/script` `strategy="lazyOnload"`.
- Real-user metrics: `useReportWebVitals` sends LCP, INP and CLS to a small `/api/vitals` endpoint, exported to the same Prometheus and Grafana as the backend, with alerts when p75 LCP passes 2.5 s.

### Load test the frontend too

The k6 run adds a `web` scenario: 3,000 virtual users loading product and category pages through the CDN, plus 500 loading cart and checkout shells. Pass criteria: p95 HTML under 400 ms, CDN hit ratio above 95%, `shop-web` CPU under 60% with no more than 4 pods.

## Start coding: order of work

1. Backend: project skeleton, common module (exceptions, responses, utils), Flyway V1 to V8, then user/auth.
2. Catalog with variants, inventory with locking, then the `ConcurrentCheckoutIT` test before writing checkout itself.
3. Cart, checkout, payments (COD first, then Razorpay), outbox and projectors.
4. Redis gate, Bloom filters, Elasticsearch, live updates service.
5. Frontend: shared API client and auth, product page and variant picker, cart, checkout.
6. k3s on the VPS, sizing script, CI with the Sonar gate, then the k6 load test.

# Identity with Keycloak

Keycloak (free, open source) owns login, registration, passwords, social login, email verification, MFA and roles. The Spring services become OAuth2 resource servers that only verify tokens. This replaces the earlier `AuthService`, `JwtTokenProvider`, `JwtAuthFilter`, the `/api/auth` endpoints, the password columns and the email Bloom filter (Keycloak checks duplicate emails itself).

## How login works

1. The browser goes to Next.js `/login`, which redirects to Keycloak (Authorization Code flow with PKCE).
2. The customer signs in or registers on Keycloak’s page (themed to match the shop).
3. Keycloak redirects back to Next.js with a code. The Next.js server exchanges it for tokens, keeps them server-side in an encrypted, HttpOnly session cookie, and never exposes them to JavaScript.
4. Next.js calls the Spring API with `Authorization: Bearer <access token>`; the browser’s own API calls go through a thin Next.js proxy route that adds the token.
5. Spring verifies the token signature against Keycloak’s public keys (cached JWKS) with no call to Keycloak per request.
6. Access tokens live 5 minutes; Next.js refreshes them with the refresh token before they expire.

This also removes the CSRF section for the API: the API no longer reads cookies, only bearer tokens. The Next.js session cookie is `SameSite=Lax` and Next.js route handlers check the `Origin` header on writes.

## Keycloak setup

Realm `shop`, roles `CUSTOMER` (default for new users) and `ADMIN`. Clients:

| Client | Type | Used by | Flow |
| --- | --- | --- | --- |
| `shop-web` | confidential | Next.js server | Authorization Code + PKCE, refresh tokens |
| `shop-api` | bearer-only (audience) | Spring API, realtime | token verification only |
| `shop-admin-cli` | confidential, service account | CI, seed scripts | Client Credentials |
| `postman` | public | developers | Authorization Code + PKCE (Postman built-in OAuth2) |

Realm settings: email as username, verify email on, brute-force detection on (5 failures, 15 min lockout), password policy (length 8, not email, not recently used), access token 5 min, SSO session idle 30 min, max 10 hours. An audience mapper adds `shop-api` to `aud` and a mapper copies realm roles into a flat `roles` claim.

The realm is exported as `keycloak/shop-realm.json` and imported on startup, so every environment is identical and version-controlled.

## Spring Boot as resource server

```xml
<!-- replaces the jjwt dependencies -->
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-oauth2-resource-server</artifactId></dependency>
```

```yaml
spring:
  security:
    oauth2:
      resourceserver:
        jwt:
          issuer-uri: https://auth.yourdomain.com/realms/shop
          jwk-set-uri: http://keycloak.shop.svc.cluster.local:8080/realms/shop/protocol/openid-connect/certs   # in-cluster, fast
          audiences: shop-api
```

```java
@Configuration @EnableMethodSecurity
public class SecurityConfig {

  @Bean
  SecurityFilterChain api(HttpSecurity http) throws Exception {
    return http
        .csrf(AbstractHttpConfigurer::disable)                       // bearer tokens only, no cookies
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(a -> a
            .requestMatchers("/actuator/health/**", "/v3/api-docs/**", "/swagger-ui/**").permitAll()
            .requestMatchers("/api/payments/webhooks/**").permitAll()  // HMAC-verified in the handler
            .requestMatchers(HttpMethod.GET, "/api/products/**", "/api/categories/**", "/api/search/**").permitAll()
            .requestMatchers("/api/admin/**").hasRole("ADMIN")
            .anyRequest().authenticated())
        .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(new KeycloakJwtConverter())))
        .exceptionHandling(e -> e
            .authenticationEntryPoint(problemEntryPoint(ErrorCode.UNAUTHORIZED))
            .accessDeniedHandler(problemDeniedHandler(ErrorCode.FORBIDDEN)))     // same ErrorResponse shape
        .build();
  }
}

/** Maps Keycloak's roles claim to Spring authorities and the token to our AuthPrincipal. */
final class KeycloakJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {
  @Override
  public AbstractAuthenticationToken convert(Jwt jwt) {
    List<String> roles = Optional.ofNullable(jwt.getClaimAsStringList("roles")).orElse(List.of());
    var authorities = roles.stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList();
    var principal = new AuthPrincipal(jwt.getSubject(), jwt.getClaimAsString("email"), Set.copyOf(roles));
    return new PrincipalJwtAuthentication(jwt, principal, authorities);
  }
}

public record AuthPrincipal(String subject, String email, Set<String> roles) {}   // subject = Keycloak user id (UUID)
```

## Customer profile table

Keycloak owns credentials; the shop keeps only what it needs to link orders to people.

```sql
-- V1__customers.sql (replaces V1__users.sql)
CREATE TABLE customers (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  keycloak_id UUID         NOT NULL UNIQUE,
  email       VARCHAR(254) NOT NULL,
  full_name   VARCHAR(120),
  version     BIGINT       NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
```

```java
/** First request from a new Keycloak user creates the profile. Race-safe with ON CONFLICT. */
@Service @RequiredArgsConstructor
public class CustomerResolver {
  private final CustomerRepository customers;
  private final Cache<String, Long> idCache = Caffeine.newBuilder().maximumSize(100_000).expireAfterAccess(Duration.ofHours(1)).build();

  public Long currentCustomerId() {
    AuthPrincipal p = SecurityUtils.currentUser();
    return idCache.get(p.subject(), sub -> customers.upsertAndGetId(UUID.fromString(sub), p.email()));
  }
}

// CustomerRepository
@Modifying
@Query(value = """
    INSERT INTO customers (keycloak_id, email) VALUES (:kc, :email)
    ON CONFLICT (keycloak_id) DO UPDATE SET email = EXCLUDED.email
    RETURNING id""", nativeQuery = true)
Long upsertAndGetId(@Param("kc") UUID keycloakId, @Param("email") String email);
```

Everywhere earlier code used `me.userId()`, it now uses `customerResolver.currentCustomerId()`. The `user_id` columns in orders, carts and payments become `customer_id`.

## Live updates service

`shop-realtime` is also a resource server (reactive variant, `ReactiveJwtDecoders.fromIssuerLocation`). The browser cannot attach a bearer token to `EventSource`, so the Next.js server issues the short `live_ticket` cookie as before, now signed with a key shared only between Next.js and `shop-realtime`, containing the Keycloak subject.

## Next.js with Keycloak

```ts
// auth.ts (Auth.js v5)
import NextAuth from "next-auth";
import Keycloak from "next-auth/providers/keycloak";

export const { handlers, auth, signIn, signOut } = NextAuth({
  providers: [Keycloak({
    clientId: process.env.KEYCLOAK_CLIENT_ID!,
    clientSecret: process.env.KEYCLOAK_CLIENT_SECRET!,
    issuer: process.env.KEYCLOAK_ISSUER!,             // https://auth.yourdomain.com/realms/shop
    checks: ["pkce", "state"],
  })],
  session: { strategy: "jwt", maxAge: 60 * 60 * 10 },  // encrypted cookie, HttpOnly
  callbacks: {
    async jwt({ token, account }) {
      if (account) return { ...token, accessToken: account.access_token, refreshToken: account.refresh_token,
                            expiresAt: account.expires_at! * 1000 };
      if (Date.now() < (token.expiresAt as number) - 30_000) return token;
      return refreshAccessToken(token);                // single-flight refresh against Keycloak
    },
    async session({ session, token }) {
      session.error = token.error as string | undefined;   // RefreshFailed -> UI signs the user out
      return session;                                       // access token NOT copied to the client session
    },
  },
});
```

```ts
// app/api/proxy/[...path]/route.ts: browser -> Next.js -> Spring, token added server-side
import { getToken } from "next-auth/jwt";
export const dynamic = "force-dynamic";

async function forward(req: Request, { params }: { params: Promise<{ path: string[] }> }) {
  const { path } = await params;
  const url = new URL(req.url);
  // Read the encrypted server-side JWT directly; the client session never carries the access token.
  const jwt = await getToken({ req, secret: process.env.AUTH_SECRET!, secureCookie: true });
  const token = typeof jwt?.accessToken === "string" ? jwt.accessToken : undefined;
  return fetch(`${process.env.API_INTERNAL_URL}/api/${path.join("/")}${url.search}`, {
    method: req.method,
    headers: { ...(token && { Authorization: `Bearer ${token}` }), "Content-Type": "application/json",
               ...(req.headers.get("idempotency-key") && { "Idempotency-Key": req.headers.get("idempotency-key")! }) },
    body: ["GET", "HEAD"].includes(req.method) ? undefined : await req.text(),
  });
}
export { forward as GET, forward as POST, forward as PUT, forward as PATCH, forward as DELETE };
```

The shared `http` client now calls `/api/proxy/...` from the browser and the Spring API directly (with the token from `auth()`) from Server Components. Public catalog calls skip the proxy and stay cacheable. Login and register buttons call `signIn("keycloak")`; register uses Keycloak’s `kc_action=register` hint.

## Keycloak deployment on k3s

```yaml
apiVersion: apps/v1
kind: Deployment
metadata: { name: keycloak, namespace: shop }
spec:
  replicas: 1                       # 2 with Infinispan clustering when a second node is added
  selector: { matchLabels: { app: keycloak } }
  template:
    metadata: { labels: { app: keycloak } }
    spec:
      containers:
        - name: keycloak
          image: quay.io/keycloak/keycloak:26.0
          args: ["start", "--optimized", "--import-realm"]
          env:
            - { name: KC_DB, value: postgres }
            - { name: KC_DB_URL, value: "jdbc:postgresql://postgres.shop.svc.cluster.local:5432/keycloak" }   # own database
            - { name: KC_DB_USERNAME, value: keycloak }
            - { name: KC_DB_PASSWORD, valueFrom: { secretKeyRef: { name: shop-secrets, key: KEYCLOAK_DB_PASSWORD } } }
            - { name: KC_HOSTNAME, value: "https://auth.yourdomain.com" }
            - { name: KC_PROXY_HEADERS, value: xforwarded }
            - { name: KC_HTTP_ENABLED, value: "true" }       # TLS ends at Traefik
            - { name: KC_HEALTH_ENABLED, value: "true" }
            - { name: KC_METRICS_ENABLED, value: "true" }
            - { name: JAVA_OPTS_KC_HEAP, value: "-XX:MaxRAMPercentage=70" }
          ports: [{ containerPort: 8080 }, { containerPort: 9000 }]
          resources: { requests: { cpu: 250m, memory: 768Mi }, limits: { memory: 1Gi } }
          readinessProbe: { httpGet: { path: /health/ready, port: 9000 } }
          volumeMounts: [{ name: realm, mountPath: /opt/keycloak/data/import }]
      volumes: [{ name: realm, configMap: { name: keycloak-realm } }]
```

Ingress `auth.yourdomain.com` → Keycloak, with the admin console (`/admin`) allowed only from your IP through a Traefik `ipAllowList` middleware. The sizing script reserves 1 GB for Keycloak.

# API documentation: Swagger and Postman

The OpenAPI spec is generated from the code (springdoc), so it can never go stale. Swagger UI is for exploring; the Postman collection is generated from the same spec and adds auth, variables and test scripts. The frontend’s TypeScript types come from the same spec too.

## Swagger with springdoc

```xml
<dependency><groupId>org.springdoc</groupId><artifactId>springdoc-openapi-starter-webmvc-ui</artifactId><version>2.6.0</version></dependency>
```

```yaml
springdoc:
  api-docs.path: /v3/api-docs
  swagger-ui:
    path: /swagger-ui.html
    oauth:
      client-id: postman              # public PKCE client, also used by Swagger's Authorize button
      use-pkce-with-authorization-code-grant: true
  default-produces-media-type: application/json
---
spring.config.activate.on-profile: prod
springdoc:
  swagger-ui.enabled: false           # UI off in production
  api-docs.enabled: true              # spec stays available behind the admin IP allow-list for CI
```

```java
@Configuration
@OpenAPIDefinition(
    info = @Info(title = "Shop API", version = "1.0", description = "E-commerce backend"),
    servers = { @Server(url = "https://api.yourdomain.com", description = "prod"), @Server(url = "http://localhost:8080", description = "local") },
    security = @SecurityRequirement(name = "keycloak"))
@SecurityScheme(name = "keycloak", type = SecuritySchemeType.OAUTH2,
    flows = @OAuthFlows(authorizationCode = @OAuthFlow(
        authorizationUrl = "${keycloak.public-url}/realms/shop/protocol/openid-connect/auth",
        tokenUrl = "${keycloak.public-url}/realms/shop/protocol/openid-connect/token")))
class OpenApiConfig {

  /** Every endpoint documents the shared error shape, so clients know what to expect. */
  @Bean
  OpenApiCustomizer errorResponses() {
    return api -> api.getPaths().values().forEach(path -> path.readOperations().forEach(op -> {
      var r = op.getResponses();
      r.addApiResponse("400", errorRef("Validation failed"));
      r.addApiResponse("401", errorRef("Not authenticated"));
      r.addApiResponse("409", errorRef("Conflict or concurrent modification"));
      r.addApiResponse("422", errorRef("Business rule violated, e.g. INSUFFICIENT_STOCK"));
      r.addApiResponse("429", errorRef("Rate limited"));
      r.addApiResponse("500", errorRef("Unexpected error"));
    }));
  }
}
```

Controllers carry `@Tag`, `@Operation(summary = ...)` and request/response examples. Example for checkout:

```java
@Tag(name = "Orders")
@Operation(summary = "Place an order from the current cart",
    description = "Idempotent: repeating the same Idempotency-Key returns the same order.")
@ApiResponse(responseCode = "201", description = "Order created")
@PostMapping("/checkout")
ResponseEntity<ApiResponse<OrderResponse>> checkout(
    @Parameter(description = "UUID per checkout attempt", required = true, example = "6f1c2a1e-3b4d-4c55-9a77-1d2e3f4a5b6c")
    @RequestHeader("Idempotency-Key") @NotBlank String key) { ... }
```

## Endpoint list

| Method | Path | Auth | Purpose |
| --- | --- | --- | --- |
| GET | `/api/categories` | public | category tree |
| GET | `/api/products?category=&page=&size=&sort=` | public | product list (cards) |
| GET | `/api/products/{slug}` | public | product page: options, variants, content |
| GET | `/api/products/{id}/stock` | public | live stock status per variant |
| GET | `/api/search?q=&category=&page=` | public | full-text search |
| GET | `/api/me` | customer | profile (creates it on first call) |
| GET | `/api/cart` | customer | current cart |
| POST | `/api/cart/items` | customer | add variant `{variantId, quantity}` |
| PATCH | `/api/cart/items/{variantId}` | customer | change quantity, with cart `version` |
| DELETE | `/api/cart/items/{variantId}` | customer | remove line |
| POST | `/api/orders/checkout` | customer | place order, header `Idempotency-Key` |
| GET | `/api/orders?before=&beforeId=&limit=` | customer | order history, keyset paging |
| GET | `/api/orders/{id}` | customer (owner) | order detail |
| POST | `/api/orders/{id}/cancel` | customer (owner) | cancel while unpaid |
| POST | `/api/payments/{orderId}/start` | customer (owner) | create payment intent `{method}` |
| POST | `/api/payments/webhooks/{method}` | HMAC signature | gateway callback |
| POST | `/api/admin/products` | admin | create product with options and variants |
| PATCH | `/api/admin/variants/{id}` | admin | price, active flag |
| POST | `/api/admin/inventory/{variantId}/adjust` | admin | stock in or out with reason |
| PATCH | `/api/admin/orders/{id}/status` | admin | ship, deliver, refund |
| GET | `/live/products/{productId}` | public, SSE | live stock |
| GET | `/live/me/orders`, `/live/me/notifications` | live ticket, SSE | live order status, notifications |

## Postman collection

Generated from the spec in CI with `openapi-to-postmanv2`, then merged with a small hand-written layer (auth, variables, tests) kept in the repo as `postman/overlay.json`. The output `postman/Shop API.postman_collection.json` and two environments are committed and attached to every release.

```bash
# scripts/postman.sh (run in CI after the app starts)
curl -s http://localhost:8080/v3/api-docs -o build/openapi.json
npx openapi-to-postmanv2 -s build/openapi.json -o build/generated.json -p \
  -O folderStrategy=Tags,requestParametersResolution=Example,includeAuthInfoInExample=false
node scripts/merge-postman.js build/generated.json postman/overlay.json > "postman/Shop API.postman_collection.json"
```

Collection-level auth (every request inherits it):

```json
"auth": {
  "type": "oauth2",
  "oauth2": [
    { "key": "grant_type", "value": "authorization_code_with_pkce" },
    { "key": "authUrl", "value": "{{keycloakUrl}}/realms/shop/protocol/openid-connect/auth" },
    { "key": "accessTokenUrl", "value": "{{keycloakUrl}}/realms/shop/protocol/openid-connect/token" },
    { "key": "clientId", "value": "postman" },
    { "key": "redirect_uri", "value": "https://oauth.pstmn.io/v1/callback" },
    { "key": "scope", "value": "openid email profile" },
    { "key": "tokenName", "value": "shop" },
    { "key": "addTokenTo", "value": "header" },
    { "key": "refreshTokenUrl", "value": "{{keycloakUrl}}/realms/shop/protocol/openid-connect/token" }
  ]
}
```

Environments (`postman/local.postman_environment.json`, `postman/staging.postman_environment.json`):

| Variable | Local | Staging |
| --- | --- | --- |
| `baseUrl` | `http://localhost:8080` | `https://api.staging.yourdomain.com` |
| `keycloakUrl` | `http://localhost:8180` | `https://auth.staging.yourdomain.com` |
| `productSlug` | `classic-t-shirt` | `classic-t-shirt` |
| `variantId` | set by tests | set by tests |
| `orderId` | set by tests | set by tests |
| `idempotencyKey` | set per request | set per request |

Collection pre-request script and tests (in the overlay):

```js
// Collection pre-request: fresh idempotency key for every checkout attempt
if (pm.request.headers.has("Idempotency-Key")) {
  pm.variables.set("idempotencyKey", crypto.randomUUID());
}

// Collection tests: every response follows the contract
pm.test("responds within 1 s", () => pm.expect(pm.response.responseTime).to.be.below(1000));
if (pm.response.code >= 400) {
  pm.test("error has code and traceId", () => {
    const e = pm.response.json();
    pm.expect(e).to.have.property("code");
    pm.expect(e).to.have.property("traceId");
  });
}
```

```js
// "Catalog / Get product page" tests: chain values for the next requests
pm.test("200", () => pm.response.to.have.status(200));
const p = pm.response.json().data;
pm.test("has variants", () => pm.expect(p.variants.length).to.be.above(0));
pm.collectionVariables.set("variantId", p.defaultVariantId);

// "Orders / Checkout" tests
pm.test("201 created", () => pm.response.to.have.status(201));
pm.collectionVariables.set("orderId", pm.response.json().data.id);
```

The collection includes a folder “Flows / Buy a T-shirt” that runs in order: product page → add to cart → checkout → checkout again with the same key (expects the same order id) → start COD payment → get order. It runs headless in CI with Newman:

```bash
npx newman run "postman/Shop API.postman_collection.json" -e postman/local.postman_environment.json \
  --folder "Flows" --env-var "accessToken=$(scripts/kc-token.sh test-customer)" --reporters cli,junit
```

`kc-token.sh` gets a token for a seeded test user from Keycloak (direct grant enabled only on the test realm), so CI needs no browser login.

# Kafka event backbone

Kafka becomes the transport between the outbox and every consumer. The outbox still guarantees nothing is lost at the source; Kafka adds durable replay, independent consumer groups, and a clean path to splitting modules into microservices later. Kafka runs in KRaft mode (no ZooKeeper).

## Flow

1. Business transaction writes the outbox row (unchanged).
2. `OutboxRelay` publishes each row to Kafka with an idempotent, acks=all producer, then marks it processed. Key = aggregate id, so all events of one product or order stay in order on one partition.
3. Each consumer group reads independently: `search-indexer`, `catalog-projector` (Mongo), `cache-invalidator`, `bloom-updater`, `live-publisher` (Redis pub/sub for SSE), `notification-service`, `order-history`.
4. A failing consumer retries with backoff, then sends the message to a dead-letter topic (`<topic>.DLT`) with the error, and moves on. Nothing blocks other consumers.

## Topics

| Topic | Key | Partitions | Retention | Events |
| --- | --- | --- | --- | --- |
| `shop.catalog.v1` | productId | 6 | 7 days | `ProductChangedEvent` |
| `shop.inventory.v1` | variantId | 12 | 3 days | `StockStatusChangedEvent` |
| `shop.orders.v1` | orderId | 12 | 30 days | `OrderStatusChangedEvent` |
| `shop.payments.v1` | orderId | 6 | 30 days | `PaymentCapturedEvent`, `PaymentFailedEvent` |
| `shop.notifications.v1` | customerId | 6 | 7 days | `NotificationCreatedEvent` |
| `*.DLT` | same | same | 30 days | failed messages |

Event envelope (JSON, versioned in the topic name; a breaking change creates `v2`):

```json
{ "eventId": "9b1d…", "type": "OrderStatusChangedEvent", "aggregateId": "88", "version": 4,
  "occurredAt": "2026-12-23T10:15:30Z", "traceId": "4bf92f…", "data": { "status": "PAID", "customerId": 17, "total": 1048.00 } }
```

## Dependencies

```xml
<dependency><groupId>org.springframework.kafka</groupId><artifactId>spring-kafka</artifactId></dependency>
<dependency><groupId>org.testcontainers</groupId><artifactId>kafka</artifactId><scope>test</scope></dependency>
```

## Configuration

```yaml
spring:
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP:localhost:9092}
    producer:
      acks: all
      retries: 2147483647
      properties:
        enable.idempotence: true
        max.in.flight.requests.per.connection: 5
        delivery.timeout.ms: 120000
        linger.ms: 5
        compression.type: zstd
      key-serializer: org.apache.kafka.common.serialization.StringSerializer
      value-serializer: org.apache.kafka.common.serialization.StringSerializer
    consumer:
      enable-auto-commit: false
      auto-offset-reset: earliest
      isolation-level: read_committed
      max-poll-records: 200
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.apache.kafka.common.serialization.StringDeserializer
    listener:
      ack-mode: record
      concurrency: 3
      observation-enabled: true      # traceId flows from producer to consumer
```

## Topics as code

```java
@Configuration
class KafkaTopicsConfig {
  @Bean NewTopic catalog()       { return topic("shop.catalog.v1", 6, Duration.ofDays(7)); }
  @Bean NewTopic inventory()     { return topic("shop.inventory.v1", 12, Duration.ofDays(3)); }
  @Bean NewTopic orders()        { return topic("shop.orders.v1", 12, Duration.ofDays(30)); }
  @Bean NewTopic payments()      { return topic("shop.payments.v1", 6, Duration.ofDays(30)); }
  @Bean NewTopic notifications() { return topic("shop.notifications.v1", 6, Duration.ofDays(7)); }

  private static NewTopic topic(String name, int partitions, Duration retention) {
    return TopicBuilder.name(name).partitions(partitions).replicas(1)       // 3 when there are 3 brokers
        .config(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(retention.toMillis()))
        .config(TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, "1")
        .build();
  }
}
```

## Outbox relay publishes to Kafka

Replaces the in-process `EventDispatcher` call. Rows are marked processed only after Kafka acknowledges them, so a crash at any point means a re-send, never a loss. Consumers deduplicate by `eventId`.

```java
@Component @RequiredArgsConstructor @Slf4j
class OutboxRelay {
  private static final int BATCH = 200;
  private static final Duration SEND_TIMEOUT = Duration.ofSeconds(10);
  private final OutboxRepository outbox;
  private final KafkaTemplate<String, String> kafka;
  private final TopicRouter topics;          // event type -> topic name
  private final TransactionTemplate tx;
  private final Clock clock;

  @Scheduled(fixedDelayString = "PT0.2S")
  @SchedulerLock(name = "outbox-relay", lockAtMostFor = "PT1M")   // one relay at a time keeps per-key order
  void drain() {
    int handled;
    do { handled = tx.execute(s -> publishBatch()); } while (handled == BATCH);
  }

  private int publishBatch() {
    List<OutboxMessage> batch = outbox.claimBatch(clock.instant(), BATCH);
    if (batch.isEmpty()) return 0;

    // Send the whole batch asynchronously, then wait once: fast and still ordered per key.
    List<CompletableFuture<SendResult<String, String>>> sends = batch.stream()
        .map(m -> kafka.send(record(m))).toList();

    for (int i = 0; i < batch.size(); i++) {
      OutboxMessage m = batch.get(i);
      try {
        sends.get(i).get(SEND_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        m.markProcessed(clock.instant());
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(e);
      } catch (ExecutionException | TimeoutException e) {
        m.markFailed(e, clock.instant(), 10);
        log.warn("Outbox {} not published yet, will retry", m.getId(), e);
        // later rows of the same key must wait: stop marking the rest of this batch
        return i;
      }
    }
    return batch.size();
  }

  private ProducerRecord<String, String> record(OutboxMessage m) {
    var r = new ProducerRecord<>(topics.forType(m.getEventType()), m.getAggregateId(), m.getPayload().toString());
    r.headers().add("eventId", m.getEventId().getBytes(StandardCharsets.UTF_8));
    r.headers().add("eventType", m.getEventType().getBytes(StandardCharsets.UTF_8));
    return r;
  }
}
```

The outbox table gains an `event_id UUID NOT NULL UNIQUE DEFAULT gen_random_uuid()` column (migration V11).

## Consumers: idempotent, retried, dead-lettered

```java
@Configuration
class KafkaErrorConfig {
  /** 5 retries with backoff, then publish to <topic>.DLT with the exception in headers. */
  @Bean
  DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
    var recoverer = new DeadLetterPublishingRecoverer(template,
        (rec, ex) -> new TopicPartition(rec.topic() + ".DLT", rec.partition()));
    var backoff = new ExponentialBackOffWithMaxRetries(5);
    backoff.setInitialInterval(500); backoff.setMultiplier(2.0); backoff.setMaxInterval(10_000);
    var handler = new DefaultErrorHandler(recoverer, backoff);
    handler.addNotRetryableExceptions(JsonProcessingException.class, IllegalArgumentException.class);  // bad data: straight to DLT
    return handler;
  }
}

/** Shared dedupe: a consumer group processes each eventId once. */
@Component @RequiredArgsConstructor
class ProcessedEvents {
  private final JdbcTemplate jdbc;
  boolean firstTime(String group, String eventId) {
    return jdbc.update("INSERT INTO processed_events(consumer_group, event_id) VALUES (?, ?::uuid) ON CONFLICT DO NOTHING",
        group, eventId) == 1;
  }
}

@Component @RequiredArgsConstructor
class SearchIndexer {
  private final ProcessedEvents processed;
  private final ElasticsearchOperations es;
  private final EventReader reader;

  @KafkaListener(topics = "shop.catalog.v1", groupId = "search-indexer")
  @Transactional
  void on(ConsumerRecord<String, String> rec, @Header("eventId") String eventId) {
    if (!processed.firstTime("search-indexer", eventId)) return;
    ProductChangedEvent e = reader.read(rec.value(), ProductChangedEvent.class);
    es.save(SearchMapper.toDoc(e));            // external version = e.version(): stale updates rejected
  }
}
```

```sql
-- V11__kafka.sql
ALTER TABLE outbox ADD COLUMN event_id UUID NOT NULL UNIQUE DEFAULT gen_random_uuid();
CREATE TABLE processed_events (
  consumer_group VARCHAR(60) NOT NULL,
  event_id       UUID        NOT NULL,
  processed_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (consumer_group, event_id)
);
-- nightly job deletes rows older than the longest topic retention (30 days)
```

The other projectors (`catalog-projector`, `cache-invalidator`, `bloom-updater`, `live-publisher`, `notification-service`) follow the same shape: one `@KafkaListener`, its own group id, the dedupe check, then the idempotent write. `shop-realtime` keeps reading Redis pub/sub; the `live-publisher` consumer bridges Kafka to Redis.

DLT handling: a Grafana alert fires when any `.DLT` topic receives a message. An admin endpoint `POST /api/admin/dlt/{topic}/replay` re-publishes DLT messages to the main topic after the cause is fixed.

## Monitoring

Kafka exposes metrics through the JMX exporter; Grafana shows consumer lag per group. Alerts: lag above 1,000 messages for 2 minutes, any DLT message, broker disk above 80%.

## Kafka on k3s

Single broker in KRaft mode as a StatefulSet (Bitnami chart or Strimzi operator). Sizing: 1 GB memory limit, `KAFKA_HEAP_OPTS=-Xms512m -Xmx512m`, 20 GB volume. The sizing script reserves 1 GB for Kafka. With a second and third VPS, move to 3 brokers and set topic replicas to 3 and `min.insync.replicas` to 2.

```bash
helm install kafka oci://registry-1.docker.io/bitnamicharts/kafka -n shop \
  --set controller.replicaCount=1 --set kraft.enabled=true \
  --set controller.resources.limits.memory=1Gi --set controller.heapOpts="-Xms512m -Xmx512m" \
  --set controller.persistence.size=20Gi --set listeners.client.protocol=PLAINTEXT   # cluster-internal only
```

## Testing

Integration tests add a Kafka Testcontainer (`@ServiceConnection KafkaContainer`). Must-pass additions: an event survives an API restart between commit and publish; a duplicate Kafka delivery changes nothing; a poison message lands in the DLT and does not stop the consumer.

# Local development: docker-compose.yml

Everything the backend needs on your PC, started with one command. Kafka UI and other tools are optional.

```yaml
# docker-compose.yml  (project root)
name: shop-local

services:
  postgres:
    image: postgres:16-alpine
    environment:
      POSTGRES_DB: shop
      POSTGRES_USER: shop
      POSTGRES_PASSWORD: ${DB_PASSWORD:-shop}
    command: ["postgres", "-c", "max_connections=200", "-c", "shared_buffers=256MB"]
    ports: ["5432:5432"]
    volumes:
      - pg-data:/var/lib/postgresql/data
      - ./docker/postgres/init:/docker-entrypoint-initdb.d:ro   # creates the keycloak database
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U shop -d shop"]
      interval: 5s
      timeout: 3s
      retries: 20

  mongo:
    image: mongo:7
    environment:
      MONGO_INITDB_ROOT_USERNAME: shop
      MONGO_INITDB_ROOT_PASSWORD: ${MONGO_PASSWORD:-shop}
    command: ["--wiredTigerCacheSizeGB", "0.5"]
    ports: ["27017:27017"]
    volumes: [mongo-data:/data/db]
    healthcheck:
      test: ["CMD", "mongosh", "--quiet", "--eval", "db.adminCommand('ping').ok"]
      interval: 10s
      timeout: 5s
      retries: 10

  redis:
    image: redis:7-alpine
    command: ["redis-server", "--appendonly", "yes", "--maxmemory", "256mb",
              "--maxmemory-policy", "noeviction", "--requirepass", "${REDIS_PASSWORD:-shop}"]
    ports: ["6379:6379"]
    volumes: [redis-data:/data]
    healthcheck:
      test: ["CMD", "redis-cli", "-a", "${REDIS_PASSWORD:-shop}", "ping"]
      interval: 5s
      timeout: 3s
      retries: 20

  elasticsearch:
    image: docker.elastic.co/elasticsearch/elasticsearch:8.15.0
    environment:
      discovery.type: single-node
      xpack.security.enabled: "false"        # local only; secured in k3s
      ES_JAVA_OPTS: "-Xms512m -Xmx512m"
    ports: ["9200:9200"]
    volumes: [es-data:/usr/share/elasticsearch/data]
    healthcheck:
      test: ["CMD-SHELL", "curl -fs http://localhost:9200/_cluster/health || exit 1"]
      interval: 10s
      timeout: 5s
      retries: 30

  kafka:
    image: apache/kafka:3.8.0
    environment:
      KAFKA_NODE_ID: 1
      KAFKA_PROCESS_ROLES: broker,controller
      KAFKA_LISTENERS: PLAINTEXT://:9092,INTERNAL://:29092,CONTROLLER://:9093
      KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://localhost:9092,INTERNAL://kafka:29092   # PC apps use 9092, containers use 29092
      KAFKA_LISTENER_SECURITY_PROTOCOL_MAP: PLAINTEXT:PLAINTEXT,INTERNAL:PLAINTEXT,CONTROLLER:PLAINTEXT
      KAFKA_INTER_BROKER_LISTENER_NAME: INTERNAL
      KAFKA_CONTROLLER_LISTENER_NAMES: CONTROLLER
      KAFKA_CONTROLLER_QUORUM_VOTERS: 1@kafka:9093
      KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 1
      KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR: 1
      KAFKA_TRANSACTION_STATE_LOG_MIN_ISR: 1
      KAFKA_AUTO_CREATE_TOPICS_ENABLE: "false"     # topics come from KafkaTopicsConfig
      KAFKA_HEAP_OPTS: "-Xms256m -Xmx512m"
    ports: ["9092:9092"]
    volumes: [kafka-data:/var/lib/kafka/data]
    healthcheck:
      test: ["CMD-SHELL", "/opt/kafka/bin/kafka-broker-api-versions.sh --bootstrap-server localhost:9092 > /dev/null 2>&1"]
      interval: 10s
      timeout: 10s
      retries: 20

  keycloak:
    image: quay.io/keycloak/keycloak:26.0
    command: ["start-dev", "--import-realm", "--http-port=8180", "--health-enabled=true"]
    environment:
      KC_BOOTSTRAP_ADMIN_USERNAME: admin
      KC_BOOTSTRAP_ADMIN_PASSWORD: ${KEYCLOAK_ADMIN_PASSWORD:-admin}
      KC_DB: postgres
      KC_DB_URL: jdbc:postgresql://postgres:5432/keycloak
      KC_DB_USERNAME: keycloak
      KC_DB_PASSWORD: ${KEYCLOAK_DB_PASSWORD:-keycloak}
    ports: ["8180:8180"]
    volumes: ["./keycloak:/opt/keycloak/data/import:ro"]   # shop-realm.json
    depends_on:
      postgres: { condition: service_healthy }

  # Optional tools: docker compose --profile tools up -d
  kafka-ui:
    image: provectuslabs/kafka-ui:latest
    profiles: [tools]
    environment:
      KAFKA_CLUSTERS_0_NAME: local
      KAFKA_CLUSTERS_0_BOOTSTRAPSERVERS: kafka:29092
    ports: ["8085:8080"]
    depends_on: [kafka]

  kibana:
    image: docker.elastic.co/kibana/kibana:8.15.0
    profiles: [tools]
    environment: { ELASTICSEARCH_HOSTS: http://elasticsearch:9200 }
    ports: ["5601:5601"]
    depends_on: [elasticsearch]

  redis-insight:
    image: redis/redisinsight:latest
    profiles: [tools]
    ports: ["5540:5540"]

volumes:
  pg-data:
  mongo-data:
  redis-data:
  es-data:
  kafka-data:
```

```sql
-- docker/postgres/init/01-keycloak.sql  (runs once, on first start)
CREATE USER keycloak WITH PASSWORD 'keycloak';
CREATE DATABASE keycloak OWNER keycloak;
```

| Service | URL on your PC |
| --- | --- |
| PostgreSQL | `localhost:5432` (user `shop`) |
| MongoDB | `mongodb://shop:shop@localhost:27017/catalog?authSource=admin` |
| Redis | `localhost:6379` (password `shop`) |
| Elasticsearch | `http://localhost:9200` |
| Kafka | `localhost:9092` |
| Keycloak | `http://localhost:8180` (admin / admin) |
| Kafka UI, Kibana, RedisInsight | `http://localhost:8085`, `:5601`, `:5540` |

Commands: `docker compose up -d` to start, `docker compose down` to stop, `docker compose down -v` to delete all data. Give Docker Desktop at least 8 GB of memory with Kafka included.

## Tools to install on the PC

| Tool | Why |
| --- | --- |
| Docker Desktop (WSL2 on Windows) | runs every service above |
| JDK 21 (Eclipse Temurin) | backend; Maven comes with the project wrapper `./mvnw` |
| Node.js 22 + pnpm | frontend |
| Git | source control |
| IntelliJ IDEA, VS Code | backend and frontend editors |
| Postman | API collection |
| k6 | load tests |
| DBeaver, MongoDB Compass | browse PostgreSQL and MongoDB |

# Multi-tenancy (many shops, one platform)

Each tenant is a separate shop with its own domain, branding, catalog, stock, customers, orders and payment keys, running on the same code and infrastructure. Model: shared database, shared schema, a `tenant_id` on every tenant-owned row, enforced twice: by the application and by PostgreSQL Row-Level Security. A bug in a query can therefore never show one shop’s data to another.

## Why this model

| Model | Isolation | Cost per shop | Fits |
| --- | --- | --- | --- |
| Database per tenant | highest | high (connections, migrations x N) | few large enterprise tenants |
| Schema per tenant | high | medium, migrations x N | tens of tenants |
| **Shared schema + `tenant_id` + RLS** | high with RLS | lowest | hundreds to thousands of shops (chosen) |

A very large tenant can later move to its own database without code changes, because every query already goes through the tenant context.

## Resolving the tenant

1. Request arrives at `shop-a.com` or `shop-a.yourplatform.com`.
2. Next.js middleware looks up the host in a cached `domain → tenant` map and passes `X-Tenant-Id` to the API (server-side only; a header sent by a browser is overwritten).
3. The Spring `TenantFilter` resolves the tenant from the host (or the internal header from Next.js), checks it is active, and stores it in a `ScopedValue` for the request.
4. If the request has a token, the token’s `tenant` claim must equal the resolved tenant, or the request is rejected with 403. A customer of shop A can never use their token on shop B.

```sql
-- V12__tenants.sql
CREATE TABLE tenants (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  slug        VARCHAR(60)  NOT NULL UNIQUE,
  name        VARCHAR(120) NOT NULL,
  status      VARCHAR(20)  NOT NULL CHECK (status IN ('ACTIVE','SUSPENDED')),
  plan        VARCHAR(20)  NOT NULL DEFAULT 'BASIC',
  settings    JSONB        NOT NULL DEFAULT '{}',   -- currency, theme, low-stock threshold
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE TABLE tenant_domains (
  domain    VARCHAR(253) PRIMARY KEY,
  tenant_id UUID NOT NULL REFERENCES tenants(id),
  verified  BOOLEAN NOT NULL DEFAULT FALSE
);

-- Every tenant-owned table gets tenant_id, and unique keys become per tenant
ALTER TABLE products          ADD COLUMN tenant_id UUID NOT NULL REFERENCES tenants(id);
ALTER TABLE product_variants  ADD COLUMN tenant_id UUID NOT NULL REFERENCES tenants(id);
ALTER TABLE inventory         ADD COLUMN tenant_id UUID NOT NULL REFERENCES tenants(id);
ALTER TABLE customers         ADD COLUMN tenant_id UUID NOT NULL REFERENCES tenants(id);
ALTER TABLE orders            ADD COLUMN tenant_id UUID NOT NULL REFERENCES tenants(id);
-- ...same for categories, options, option values, reservations, cart_items, order_lines,
--    payments, notifications, outbox, processed_webhooks

ALTER TABLE products DROP CONSTRAINT products_slug_key,
                     ADD CONSTRAINT uk_products_tenant_slug UNIQUE (tenant_id, slug);
ALTER TABLE product_variants DROP CONSTRAINT product_variants_sku_key,
                     ADD CONSTRAINT uk_variants_tenant_sku UNIQUE (tenant_id, sku);
ALTER TABLE customers DROP CONSTRAINT customers_keycloak_id_key,
                     ADD CONSTRAINT uk_customers_tenant_kc UNIQUE (tenant_id, keycloak_id);
ALTER TABLE orders DROP CONSTRAINT orders_idempotency_key_key,
                     ADD CONSTRAINT uk_orders_tenant_idem UNIQUE (tenant_id, idempotency_key);

-- tenant_id leads every hot index so each shop's rows are contiguous
CREATE INDEX idx_products_tenant_active ON products (tenant_id, category_id, id) WHERE active;
CREATE INDEX idx_orders_tenant_customer ON orders (tenant_id, customer_id, created_at DESC, id DESC);
```

## Enforcement layer 1: PostgreSQL Row-Level Security

The app connects as `shop_app`, a role without `BYPASSRLS`. Every transaction sets the tenant with `SET LOCAL`, which is transaction-scoped and therefore safe with PgBouncer transaction pooling.

```sql
-- V13__rls.sql (repeated for every tenant-owned table)
ALTER TABLE products ENABLE ROW LEVEL SECURITY;
ALTER TABLE products FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON products
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);
-- current_setting without the missing_ok flag raises an error if no tenant is set,
-- so a forgotten tenant context fails loudly instead of returning everything.
```

Platform jobs that must see all tenants (outbox relay, reservation expiry, backups) use a separate `shop_platform` role with `BYPASSRLS`, a separate DataSource, and live in a `platform` package that ArchUnit keeps away from request code.

## Enforcement layer 2: the application

```java
public final class TenantContext {
  public static final ScopedValue<TenantId> CURRENT = ScopedValue.newInstance();   // Java 21+, safe with virtual threads
  private TenantContext() {}
  public static TenantId require() {
    if (!CURRENT.isBound()) throw new IllegalStateException("No tenant in context");
    return CURRENT.get();
  }
}
public record TenantId(UUID value) {}

@Component @RequiredArgsConstructor
class TenantFilter extends OncePerRequestFilter {
  private final TenantDirectory tenants;       // Caffeine-cached domain -> tenant, refreshed by TenantChangedEvent

  @Override
  protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
      throws ServletException, IOException {
    Optional<Tenant> tenant = tenants.resolve(req);   // internal header from Next.js, else Host
    if (tenant.isEmpty() || !tenant.get().active()) {
      res.sendError(HttpStatus.NOT_FOUND.value());
      return;
    }
    try {
      ScopedValue.where(TenantContext.CURRENT, tenant.get().id()).call(() -> { chain.doFilter(req, res); return null; });
    } catch (ServletException | IOException | RuntimeException e) {
      throw e;
    } catch (Exception e) {
      throw new ServletException(e);
    }
  }
}

/** Sets app.tenant_id at the start of every transaction on the request DataSource. */
@Component @RequiredArgsConstructor
class TenantTransactionListener implements TransactionSynchronization {
  private final JdbcTemplate jdbc;
  @EventListener
  void onBegin(TransactionBeganEvent e) {     // published by a small JpaTransactionManager subclass
    jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class,
        TenantContext.require().value().toString());     // true = local to this transaction
  }
}

/** Hibernate also stamps and filters tenant_id, so even native mistakes are caught twice. */
@MappedSuperclass @Getter
@FilterDef(name = "tenant", parameters = @ParamDef(name = "tenantId", type = UUID.class), defaultCondition = "tenant_id = :tenantId")
@Filter(name = "tenant")
public abstract class TenantEntity extends BaseEntity {
  @Column(name = "tenant_id", nullable = false, updatable = false) private UUID tenantId;
  @PrePersist void stampTenant() { this.tenantId = TenantContext.require().value(); }
}
```

The security check that ties token to shop:

```java
// in KeycloakJwtConverter: reject tokens issued for another shop
String tokenTenant = jwt.getClaimAsString("tenant");
if (!TenantContext.require().value().toString().equals(tokenTenant))
  throw new AccessDeniedException("Token belongs to another shop");
```

Async work keeps the tenant: `ContextPropagatingDecorator` re-binds the `ScopedValue` in the virtual thread, and every Kafka event carries a `tenantId` header that consumers bind before touching the database.

## Every other store is tenant-aware

| Store | How tenants are separated |
| --- | --- |
| Redis | every key prefixed `t:{tenantId}:` (cache, cart, stock gate, Bloom filters, rate limits); `{tenantId}` hash tag keeps one shop’s keys together |
| MongoDB | `tenantId` field on every document, compound indexes start with it, repository methods take `TenantId` |
| Elasticsearch | one shared index with a `tenantId` keyword field; each query wraps a mandatory `term` filter; very large tenants get their own index via an alias |
| Kafka | `tenantId` record header, record key `tenantId:aggregateId`; consumers bind the tenant before processing |
| MinIO | object keys `tenants/{tenantId}/...`; presigned URLs only for the current tenant’s prefix |
| Keycloak | one realm `shop` with Keycloak Organizations: one organization per tenant, `tenant` claim added by a mapper; shop admins are organization members with the `SHOP_ADMIN` role |
| SSE | channels `live:t:{tenantId}:product:{id}`; the live ticket carries the tenant |

## Roles

| Role | Scope | Can do |
| --- | --- | --- |
| `PLATFORM_ADMIN` | whole platform | create and suspend shops, plans, billing, view metrics |
| `SHOP_ADMIN` | one tenant | catalog, stock, orders, payment keys, domain, branding |
| `SHOP_STAFF` | one tenant | orders and stock only |
| `CUSTOMER` | one tenant | shop, cart, orders |

## Fairness: one shop cannot slow down the others

- Rate limits per tenant (Bucket4j key `t:{tenantId}`) on top of per-user limits, sized by plan.
- Bulkheads per tenant for checkout: at most 50 concurrent checkouts per shop, so one flash sale cannot take all DB connections.
- Per-tenant metrics (`tenant` tag on request metrics, top 50 tenants only to limit cardinality) and an alert when one tenant uses over 40% of DB time.

## Payment keys per shop

Each shop brings its own gateway account. Keys are stored encrypted (AES-GCM, key from Secrets Manager or a sealed Kubernetes secret, rotated yearly) in `tenant_payment_settings`, decrypted only inside `PaymentGatewayFactory`, never logged, never returned by any API. Webhook URLs include the tenant: `/api/payments/webhooks/{tenantSlug}/{method}`, and the HMAC is checked with that shop’s secret.

## Onboarding a new shop

`POST /api/platform/tenants` (PLATFORM\_ADMIN) runs one transaction: tenant row, default settings, subdomain `{slug}.yourplatform.com`, then via outbox: Keycloak organization, MinIO prefix, default categories. Custom domains are verified with a DNS TXT record, then cert-manager issues a certificate through the HTTP-01 challenge on the shared Traefik ingress.

## Frontend

```ts
// middleware.ts: host -> tenant, cached at the edge for 5 minutes
export async function middleware(req: NextRequest) {
  const host = req.headers.get("host")?.toLowerCase() ?? "";
  const tenant = await tenantForHost(host);              // fetch + in-memory LRU
  if (!tenant) return NextResponse.rewrite(new URL("/shop-not-found", req.url));
  const headers = new Headers(req.headers);
  headers.set("x-tenant-id", tenant.id);               // overwrites anything the browser sent
  return NextResponse.next({ request: { headers } });
}
```

Theme (logo, colours, fonts) comes from `tenants.settings` and is applied with CSS variables in the root layout. ISR cache tags and CDN cache keys include the host, so shop A’s cached page is never served on shop B.

## Tests that prove isolation

1. Two tenants with identical slugs and SKUs: each sees only its own product.
2. Repository call with no tenant bound: fails with an exception, not an empty or full result.
3. Raw SQL `SELECT * FROM orders` as `shop_app` with tenant A: returns only A’s orders (RLS).
4. Customer token of shop A on shop B’s domain: 403.
5. Kafka event for tenant B processed while tenant A is bound elsewhere: writes only B’s rows.
6. Redis, Elasticsearch, Mongo and MinIO each: a read for tenant A never returns B’s data.
7. Load: one tenant at 10x traffic; other tenants’ p95 stays within target.

# Object storage with MinIO

MinIO (free, S3-compatible) stores product images, invoices, CSV imports and exports. The app talks to it with the AWS S3 SDK, so moving to any S3 service later is a configuration change.

## Buckets

| Bucket | Content | Access | Lifecycle |
| --- | --- | --- | --- |
| `shop-media` | product and brand images | public read through the CDN, write via presigned URL | keep |
| `shop-private` | invoices, exports, import files | private, presigned GET (5 min) | exports deleted after 7 days |
| `shop-backups` | database dumps | private, backup job only | 30 days, versioning on |

Keys: `tenants/{tenantId}/products/{productId}/{uuid}.{ext}`, so a tenant’s files are one prefix and easy to export or delete.

## Upload flow (browser uploads directly, the API never streams files)

1. Admin picks an image; the browser calls `POST /api/admin/media/upload-url` with file name, type and size.
2. The API checks role, type (`image/jpeg`, `image/png`, `image/webp`, `image/avif`), size (max 10 MB), builds the tenant-scoped key, and returns a presigned PUT URL valid 5 minutes with the content type and length locked.
3. The browser PUTs the file straight to MinIO.
4. The browser calls `POST /api/admin/media/confirm`; the API checks the object exists and its real size and type, records it in `media` (tenant-scoped), and publishes `MediaUploadedEvent`.
5. A consumer creates resized WebP/AVIF variants (480, 960, 1600 px) with an image library, strips EXIF metadata, and stores them next to the original.

```xml
<dependency><groupId>software.amazon.awssdk</groupId><artifactId>s3</artifactId><version>2.28.16</version></dependency>
```

```yaml
app:
  storage:
    endpoint: ${S3_ENDPOINT:http://localhost:9000}
    public-base-url: ${MEDIA_CDN_URL:http://localhost:9000/shop-media}
    region: us-east-1
    access-key: ${S3_ACCESS_KEY}
    secret-key: ${S3_SECRET_KEY}
    media-bucket: shop-media
    private-bucket: shop-private
```

```java
/** Port: domain code depends on this, not on S3 (DIP). */
public interface ObjectStorage {
  PresignedUpload presignUpload(String key, String contentType, long contentLength, Duration ttl);
  URI presignDownload(String key, Duration ttl);
  Optional<ObjectInfo> stat(String key);
  void delete(String key);
}

@Component
class S3ObjectStorage implements ObjectStorage {
  private final S3Presigner presigner;
  private final S3Client s3;
  private final StorageProperties props;

  S3ObjectStorage(StorageProperties props) {
    this.props = props;
    var creds = StaticCredentialsProvider.create(AwsBasicCredentials.create(props.accessKey(), props.secretKey()));
    var cfg = S3Configuration.builder().pathStyleAccessEnabled(true).build();   // MinIO needs path-style
    this.s3 = S3Client.builder().endpointOverride(URI.create(props.endpoint())).region(Region.of(props.region()))
        .credentialsProvider(creds).serviceConfiguration(cfg).build();
    this.presigner = S3Presigner.builder().endpointOverride(URI.create(props.endpoint())).region(Region.of(props.region()))
        .credentialsProvider(creds).serviceConfiguration(cfg).build();
  }

  @Override
  public PresignedUpload presignUpload(String key, String contentType, long contentLength, Duration ttl) {
    var put = PutObjectRequest.builder().bucket(props.mediaBucket()).key(key)
        .contentType(contentType).contentLength(contentLength).build();
    var signed = presigner.presignPutObject(b -> b.signatureDuration(ttl).putObjectRequest(put));
    return new PresignedUpload(signed.url().toString(), signed.signedHeaders());
  }

  @Override
  public Optional<ObjectInfo> stat(String key) {
    try {
      var h = s3.headObject(b -> b.bucket(props.mediaBucket()).key(key));
      return Optional.of(new ObjectInfo(h.contentLength(), h.contentType()));
    } catch (NoSuchKeyException e) {
      return Optional.empty();
    }
  }
  // presignDownload and delete follow the same shape
}

@Service @RequiredArgsConstructor
class MediaService {
  private static final Set<String> ALLOWED = Set.of("image/jpeg", "image/png", "image/webp", "image/avif");
  private static final long MAX_BYTES = 10L * 1024 * 1024;
  private final ObjectStorage storage;

  public PresignedUpload uploadUrl(long productId, String contentType, long size) {
    Preconditions.check(ALLOWED.contains(contentType), "Unsupported image type");
    Preconditions.check(size > 0 && size <= MAX_BYTES, "Image must be under 10 MB");
    String key = "tenants/%s/products/%d/%s.%s".formatted(
        TenantContext.require().value(), productId, UUID.randomUUID(), extensionOf(contentType));
    return storage.presignUpload(key, contentType, size, Duration.ofMinutes(5));
  }

  @Transactional
  public Media confirm(String key) {
    Preconditions.check(key.startsWith("tenants/" + TenantContext.require().value() + "/"), "Not your file");   // no cross-tenant keys
    ObjectInfo info = storage.stat(key).orElseThrow(() -> new NotFoundException("Upload", key));
    Preconditions.check(ALLOWED.contains(info.contentType()) && info.size() <= MAX_BYTES, "Invalid upload");
    return mediaRepository.save(Media.of(key, info));          // publishes MediaUploadedEvent via outbox
  }
}
```

Images are served through the CDN (`media.yourplatform.com` → MinIO `shop-media`, cached 1 year because keys never change). `next/image` uses that host.

## MinIO locally and on k3s

Add to `docker-compose.yml`:

```yaml
  minio:
    image: minio/minio:latest
    command: ["server", "/data", "--console-address", ":9001"]
    environment:
      MINIO_ROOT_USER: ${MINIO_ROOT_USER:-minio}
      MINIO_ROOT_PASSWORD: ${MINIO_ROOT_PASSWORD:-minio12345}
    ports: ["9000:9000", "9001:9001"]          # API and web console
    volumes: [minio-data:/data]
    healthcheck:
      test: ["CMD", "mc", "ready", "local"]
      interval: 10s
      timeout: 5s
      retries: 10

  minio-init:                                  # creates buckets and policies once
    image: minio/mc:latest
    depends_on: { minio: { condition: service_healthy } }
    entrypoint: >
      /bin/sh -c "
      mc alias set local http://minio:9000 $${MINIO_ROOT_USER:-minio} $${MINIO_ROOT_PASSWORD:-minio12345} &&
      mc mb --ignore-existing local/shop-media local/shop-private local/shop-backups &&
      mc anonymous set download local/shop-media &&
      mc version enable local/shop-backups &&
      mc ilm rule add --prefix exports/ --expire-days 7 local/shop-private"

# and under volumes:
  minio-data:
```

Local URLs: API `http://localhost:9000`, console `http://localhost:9001`. On k3s, MinIO runs as a single-node StatefulSet with a 50 GB volume and a 512 MB limit (the sizing script reserves it); with more nodes, switch to distributed mode with erasure coding. The app uses a dedicated MinIO user with a policy limited to the three buckets, never the root account. Database backups now go to `shop-backups` in MinIO and are copied off the VPS with `mc mirror` to a free external S3 tier.
