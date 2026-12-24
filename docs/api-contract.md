# API contract

Working agreement between backend and frontend while both are built. The OpenAPI spec replaces it once generated.
Success: `{success, message, data, timestamp}`. Errors: `{status, code, message, path, traceId, fieldErrors, details}`.
Lists: `data = {items, page, size, totalItems, totalPages, last}`, zero-based `page`. Shop = request host, or
`X-Tenant-Id` + `X-Internal-Token` from the Next.js server. Money is a JSON number in rupees.

Stock status: `IN_STOCK | LOW_STOCK | OUT_OF_STOCK`. Order status: `PENDING_PAYMENT | PAID | SHIPPED | DELIVERED |
CANCELLED | EXPIRED | REFUNDED`.

## Public
| Call | Data |
| --- | --- |
| GET /api/shop | `{id, slug, name, settings}` |
| GET /api/categories | `[{id, name}]` |
| GET /api/products?category=&page=&size=&sort=newest\|price_asc\|price_desc | page of card `{id, slug, name, categoryId, minPrice, maxPrice, mrp, imageUrl, stock}` |
| GET /api/products/{slug} | `{id, slug, name, categoryId, options:[{id,name,values:[{id,value,swatch}]}], variants:[{id,sku,optionValueIds,price,mrp,stock}], defaultVariantId, content:{description, attributes, imagesByOptionValue, images}}` |
| GET /api/products/{id}/stock | `{variantId: status}` |
| GET /api/search?q=&category=&page=&size= | page of cards |

## Buyer (CUSTOMER)
| Call | Data |
| --- | --- |
| GET /api/me ; POST /api/me/join (204) | `{customerId, email, roles}` |
| GET /api/cart | `{version, lines:[{variantId, productId, productSlug, productName, label, imageUrl, unitPrice, mrp, quantity, lineTotal, stock, sellable}], subtotal, itemCount}` |
| POST /api/cart/items `{variantId, quantity}` ; PATCH /api/cart/items/{variantId} `{quantity, version}` ; DELETE | cart |
| GET /api/wishlist | `[{variantId, productId, productSlug, productName, label, imageUrl, price, mrp, stock, sellable, addedAt}]` |
| PUT /api/wishlist/{variantId} ; DELETE (204) ; POST /api/wishlist/{variantId}/move-to-cart | wishlist / - / cart |
| POST /api/orders/checkout `{shippingAddress:{fullName, phone, line1, line2, city, state, pincode}}`, header Idempotency-Key | 201 order |
| GET /api/orders?before=&beforeId=&limit= | `[order]`, newest first |
| GET /api/orders/{id} ; POST /api/orders/{id}/cancel | `{id, status, paymentMethod, total, currency, lines:[{variantId, productName, variantLabel, unitPrice, quantity}], shippingAddress, createdAt}` |
| GET /api/payments/methods | `["COD","RAZORPAY"]`, only what this shop can take |
| POST /api/payments/{orderId}/start `{method: COD\|RAZORPAY}` | `{paymentId, method, gatewayRef, clientSecret, publicKey, amountMinor, currency}` |
| GET /api/notifications ; POST /api/notifications/{id}/read (204) | page of `{id, title, link, read, createdAt}` |

## Seller (SHOP_ADMIN; SHOP_STAFF for inventory and orders)
| Call | Data |
| --- | --- |
| GET /api/admin/products?q=&page=&size= ; GET /api/admin/products/{id} | includes inactive, exact stock per variant |
| POST /api/admin/products | doc body plus `description`, `attributes`; 201 |
| PATCH /api/admin/products/{id} `{name, categoryId, active, description, attributes, version}` | product |
| DELETE /api/admin/products/{id} | 204; gone from the shop and the seller's lists, orders keep their lines, the slug and SKUs are free again |
| POST /api/admin/products/{id}/variants `{options: [{name, values}], variants}` | 201, product; `options` lists only new values of existing options, `variants` as in create |
| PATCH /api/admin/variants/{id} `{price, mrp, active, version}` | variant |
| POST /api/admin/categories `{name}` ; PATCH /{id} ; DELETE /{id} | category |
| GET /api/admin/inventory?lowStock=&page= | page of `{variantId, productName, label, sku, available, reserved, status}` |
| POST /api/admin/inventory/{variantId}/adjust `{delta, reason}` | row |
| POST /api/admin/media/upload-url `{productId, fileName, contentType, size}` | `{url, headers, key}` |
| POST /api/admin/media/confirm `{productId, key, optionValueId?}` | `{id, url}` |
| GET /api/admin/orders?status=&page= ; GET /{id} ; PATCH /{id}/status `{status, restock?}` | orders with customerEmail |
| GET /api/admin/summary | `{ordersToday, revenueToday, pendingOrders, lowStockVariants, revenueByDay:[{date, revenue, orders}]}`, last 14 days, oldest first |

Cash on delivery: the order becomes `PAID` (confirmed, `paymentMethod: "COD"`) at once, the money is recorded on
`DELIVERED`. Until it is shipped the seller can move it to `CANCELLED`; `REFUNDED` is only for money that was received. Show it as "Confirmed, pay on delivery".

Stock returns by itself when an order is cancelled, expires or is refunded before shipping. For a refund after
delivery, `restock: true` puts the items back on sale.

Webhook: `POST /api/payments/webhooks/{shopSlug}/razorpay` with `X-Razorpay-Signature`; answers 204.

## Platform admin (PLATFORM_ADMIN)
GET /api/platform/tenants, POST `{slug, name, plan}`, PATCH /{id}/status `{active}`, GET /api/platform/summary
`{shops, activeShops, ordersToday, revenueToday}`

POST /api/platform/dlt/{topic}/replay sends parked messages back to their topic once the cause is fixed: `{messages}`

## Live (shop-realtime, port 8090, SSE event `update`)
`GET /live/products/{productId}?tenant={tenantId}`, `/live/me/orders`, `/live/me/notifications` (cookie `live_ticket`:
HS256 JWT signed by the Next.js server, claims `sub`, `tenant`, `aud=shop-live`, 2 minutes).
Message `{type: stock|order|notification, id, data, version}`.
Redis channels: `live:t:{tenantId}:product:{productId}`, `live:t:{tenantId}:user:{keycloakSubject}`.
