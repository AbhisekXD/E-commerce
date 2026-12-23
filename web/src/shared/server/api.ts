import "server-only";
import { notFound } from "next/navigation";
import { serverEnv } from "@/shared/config/env";
import { ApiError } from "../api/errors";
import { request, type RequestOptions } from "../api/request";
import type { Session } from "./session";

/** Headers that tell the API which shop is meant. The token is what makes the API believe X-Tenant-Id. */
export function shopHeaders(shopId: string | null): Record<string, string> {
  return { "X-Internal-Token": serverEnv().INTERNAL_API_TOKEN, ...(shopId && { "X-Tenant-Id": shopId }) };
}

/** Public data, the same for every visitor, so it is cached per shop. */
export function publicApi<T>(shopId: string, path: string, revalidate: number, tags: string[]): Promise<T> {
  return request<T>(serverEnv().API_INTERNAL_URL + path, {
    headers: shopHeaders(shopId),
    next: { revalidate, tags: tags.map((t) => shopTag(shopId, t)) },
  });
}

export const shopTag = (shopId: string, tag: string) => `shop:${shopId}:${tag}`;

/** Data of one signed-in person; never cached. */
export function sessionApi<T>(session: Session, shopId: string | null, path: string, options: RequestOptions = {}): Promise<T> {
  return request<T>(serverEnv().API_INTERNAL_URL + path, {
    ...options,
    cache: "no-store",
    headers: { ...shopHeaders(shopId), Authorization: `Bearer ${session.accessToken}` },
  });
}

export async function orNotFound<T>(call: Promise<T>): Promise<T> {
  try {
    return await call;
  } catch (e) {
    if (e instanceof ApiError && e.code === "RESOURCE_NOT_FOUND") notFound();
    throw e;
  }
}
