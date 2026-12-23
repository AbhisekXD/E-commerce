import { ApiError, toApiError } from "./errors";

export interface RequestOptions extends Omit<RequestInit, "body"> {
  body?: unknown;
  timeoutMs?: number;
}

/** Only the number form of Retry-After; the API sends no dates. */
const waitSeconds = (raw: string | null) => (raw && /^\d{1,5}$/.test(raw) ? Number(raw) : undefined);

/** Sends JSON, unwraps `data`, and turns every failure into an ApiError. Shared by browser and server clients. */
export async function request<T>(url: string, { body, timeoutMs = 10_000, headers, ...init }: RequestOptions = {}): Promise<T> {
  let res: Response;
  let payload: unknown;
  try {
    const all = new Headers(headers);
    all.set("Accept", "application/json");
    if (body !== undefined) all.set("Content-Type", "application/json");
    res = await fetch(url, {
      ...init,
      headers: all,
      signal: init.signal ?? AbortSignal.timeout(timeoutMs),
      ...(body !== undefined && { body: JSON.stringify(body) }),
    });
    if (res.status === 204) return undefined as T;
    payload = await res.json().catch(() => null);
  } catch (e) {
    if (e instanceof DOMException && (e.name === "TimeoutError" || e.name === "AbortError")) {
      throw new ApiError(0, "TIMEOUT", "The request took too long");
    }
    throw new ApiError(0, "NETWORK_ERROR", "The server could not be reached");
  }
  if (!res.ok) throw toApiError(res.status, payload, waitSeconds(res.headers.get("retry-after")));
  if (typeof payload === "object" && payload !== null && "data" in payload) return payload.data as T;
  return payload as T;
}
