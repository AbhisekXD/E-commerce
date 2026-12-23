import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";

export const server = setupServer();
export const url = (path: string) => `http://shop-a.localhost:3000${path}`;
export const ok = (data: unknown, status = 200) => HttpResponse.json({ success: true, message: null, data, timestamp: "2026-12-24T00:00:00Z" }, { status });
export const problem = (status: number, code: string, extra: object = {}) => HttpResponse.json({ status, code, message: `${code} happened`, ...extra }, { status });

export const buyer = { subject: "u-1", name: "Asha Rao", email: "asha@shop.test", roles: ["CUSTOMER"], tenant: "11111111-1111-4111-8111-111111111111" };
export const signedIn = (user: object | null = buyer) => http.get(url("/api/session"), () => HttpResponse.json({ user }));
export { http };
