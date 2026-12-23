// Turns the local Keycloak realm into the production one: no test users, no command-line login client,
// your own domain in the redirect addresses, and secrets only from the environment.
//
//   node scripts/production-realm.mjs example.com |
//     kubectl -n shop create configmap keycloak-realm --from-file=shop-realm.json=/dev/stdin
import { readFileSync } from "node:fs";

const domain = process.argv[2];
if (!/^[a-z0-9-]+(\.[a-z0-9-]+)+$/.test(domain ?? "")) {
  console.error("Usage: node scripts/production-realm.mjs <domain>");
  process.exit(1);
}

const realm = JSON.parse(readFileSync(new URL("../keycloak/shop-realm.json", import.meta.url), "utf8"));

realm.users = realm.users.filter((user) => user.serviceAccountClientId);
realm.clients = realm.clients.filter((client) => !["shop-cli", "postman"].includes(client.clientId));
realm.verifyEmail = true;

for (const client of realm.clients) {
  // "${NAME:local default}" becomes "${NAME}": without the variable there must be no known fallback.
  if (client.secret) client.secret = client.secret.replace(/^\$\{([A-Z_]+):.*\}$/, "${$1}");
}

// Keycloak allows a wildcard only at the end of a redirect address, so each shop is added by name when it
// is created. See "Adding a shop" in k8s/README.md.
const web = realm.clients.find((client) => client.clientId === "shop-web");
web.redirectUris = [`https://admin.${domain}/*`];

const text = JSON.stringify(realm, null, 2);
const leftover = text.match(/localhost|local-dev|shop\.test|\$\{[A-Z_]+:/);
if (leftover) {
  console.error(`Refusing to write a realm that still contains "${leftover[0]}".`);
  process.exit(1);
}
process.stdout.write(text + "\n");
