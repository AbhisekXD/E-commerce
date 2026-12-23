// Shoppers looking around: lists, product pages, live stock status, search.
//   k6 run -e BASE_URL=https://shop-a.example.com load/browse.js
//   k6 run -e BASE_URL=... -e VUS=20 -e RAMP=10s -e HOLD=30s load/browse.js     (quick check)
import http from "k6/http";
import { check, sleep } from "k6";
import { params, pick } from "./lib.js";

const BASE = __ENV.BASE_URL || "http://shop-a.localhost:8080";
const VUS = Number(__ENV.VUS || 4500);
const RAMP = __ENV.RAMP || "3m";

export const options = {
  scenarios: {
    browse: {
      executor: "ramping-vus",
      startVUs: 0,
      stages: [
        { duration: RAMP, target: VUS },
        { duration: __ENV.HOLD || "10m", target: VUS },
        { duration: RAMP, target: 0 },
      ],
    },
  },
  thresholds: {
    http_req_failed: ["rate<0.001"],
    http_req_duration: ["p(95)<300"],
    checks: ["rate>0.999"],
  },
};

export function setup() {
  const list = http.get(`${BASE}/api/products?page=0&size=50`, params());
  const items = list.status === 200 ? list.json("data.items") : [];
  if (!items.length) throw new Error(`No products at ${BASE} (HTTP ${list.status}). Seed the catalog first.`);
  return { products: items.map(({ id, slug, name }) => ({ id, slug, name })) };
}

export default function ({ products }) {
  const product = pick(products);
  const get = (path, name) => {
    const res = http.get(`${BASE}${path}`, params({}, name));
    check(res, { [`${name} is 200`]: (r) => r.status === 200 });
  };

  get("/api/products?page=0&size=20", "list");
  sleep(1 + Math.random() * 2);
  get(`/api/products/${product.slug}`, "product");
  get(`/api/products/${product.id}/stock`, "stock");
  if (Math.random() < 0.3) get(`/api/search?q=${encodeURIComponent(product.name.split(" ")[0])}`, "search");
  sleep(2 + Math.random() * 4);
}
