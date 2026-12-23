import { request, type RequestOptions } from "./request";

/** Browser client. Goes through the Next.js proxy, which adds the shop and the access token. */
export const http = <T>(path: `/api/${string}`, options?: RequestOptions): Promise<T> =>
  request<T>(path.replace(/^\/api\//, "/api/proxy/"), options);
