// Shared by the load tests.
import http from "k6/http";

export const pick = (list) => list[Math.floor(Math.random() * list.length)];

/**
 * Behind the ingress the shop is found by host name. When the API is called directly, set TENANT_ID and
 * INTERNAL_API_TOKEN instead, like the Next.js server does.
 */
export function params(headers = {}, name) {
  const shop = __ENV.TENANT_ID
    ? { "X-Tenant-Id": __ENV.TENANT_ID, "X-Internal-Token": __ENV.INTERNAL_API_TOKEN }
    : {};
  return { headers: { ...shop, ...headers }, tags: name ? { name } : {} };
}

/** Password login through the shop-cli client, which exists only in the local and staging realms. */
export function login(username, password) {
  const url = __ENV.KEYCLOAK_URL || "http://localhost:8180";
  const res = http.post(
    `${url}/realms/shop/protocol/openid-connect/token`,
    { grant_type: "password", client_id: "shop-cli", username, password },
    { tags: { name: "login" } },
  );
  if (res.status !== 200) throw new Error(`Login failed for ${username} (HTTP ${res.status})`);
  return res.json("access_token");
}
