// Many buyers, few units: everybody buys the same variant at the same moment.
//   k6 run -e BASE_URL=... -e VARIANT_ID=5001 -e STOCK=50 -e USERS_FILE=./users.json load/flash-sale.js
// USERS_FILE is a JSON list of {"username", "password"}: test accounts, never real customers, never committed.
// VARIANT_ID must have exactly STOCK units on sale before the run.
import http from "k6/http";
import { check } from "k6";
import exec from "k6/execution";
import { SharedArray } from "k6/data";
import { Counter, Trend } from "k6/metrics";
import { login, params } from "./lib.js";

const BASE = __ENV.BASE_URL || "http://shop-a.localhost:8080";
const VARIANT_ID = Number(__ENV.VARIANT_ID);
const STOCK = Number(__ENV.STOCK || 50);
const BUYERS = Number(__ENV.BUYERS || 200);
const users = new SharedArray("users", () => JSON.parse(open(__ENV.USERS_FILE || "./users.json")));

const placed = new Counter("orders_placed");
const soldOut = new Counter("orders_sold_out");
const duplicates = new Counter("orders_duplicated");
const checkoutTime = new Trend("checkout_time", true);

// Sold out is an expected answer here, not a failure.
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 299 }, 409, 422));

export const options = {
  setupTimeout: "5m",
  scenarios: { rush: { executor: "per-vu-iterations", vus: BUYERS, iterations: 1, maxDuration: "3m" } },
  thresholds: {
    orders_placed: [`count==${Math.min(STOCK, BUYERS)}`],
    orders_duplicated: ["count==0"],
    checkout_time: ["p(95)<800"],
    http_req_failed: ["rate<0.001"],
  },
};

export function setup() {
  if (!VARIANT_ID) throw new Error("Set VARIANT_ID");
  if (users.length < BUYERS) throw new Error(`Need ${BUYERS} test users, found ${users.length}`);
  // Tokens live 5 minutes; logging in first keeps Keycloak out of the measurement.
  return { run: Date.now(), tokens: users.slice(0, BUYERS).map((u) => login(u.username, u.password)) };
}

export default function ({ run, tokens }) {
  const headers = { Authorization: `Bearer ${tokens[exec.vu.idInTest - 1]}`, "Content-Type": "application/json" };
  http.post(`${BASE}/api/me/join`, null, params(headers, "join"));
  const cart = http.post(`${BASE}/api/cart/items`, JSON.stringify({ variantId: VARIANT_ID, quantity: 1 }), params(headers, "cart"));
  if (cart.status === 409 || cart.status === 422) {
    soldOut.add(1);
    return;
  }

  const body = JSON.stringify({
    shippingAddress: {
      fullName: "Load Test", phone: "9000000000", line1: "1 Test Road", line2: null,
      city: "Bengaluru", state: "Karnataka", pincode: "560001",
    },
  });
  const order = params({ ...headers, "Idempotency-Key": `load-${run}-${exec.vu.idInTest}` }, "checkout");
  const first = http.post(`${BASE}/api/orders/checkout`, body, order);
  checkoutTime.add(first.timings.duration);
  check(first, { "ordered or sold out": (r) => [201, 409, 422].includes(r.status) });

  if (first.status === 201) {
    placed.add(1);
    // An impatient second click with the same key must give back the same order.
    const again = http.post(`${BASE}/api/orders/checkout`, body, order);
    if (again.json("data.id") !== first.json("data.id")) duplicates.add(1);
  } else {
    soldOut.add(1);
  }
}
