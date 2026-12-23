import { z } from "zod";

export const errorCodes = [
  "VALIDATION_FAILED", "UNAUTHORIZED", "FORBIDDEN", "RESOURCE_NOT_FOUND", "DUPLICATE_RESOURCE",
  "CONCURRENT_MODIFICATION", "INSUFFICIENT_STOCK", "BUSINESS_RULE_VIOLATION", "PAYMENT_FAILED",
  "METHOD_NOT_ALLOWED", "NOT_ACCEPTABLE", "UNSUPPORTED_MEDIA_TYPE", "RATE_LIMITED", "SERVICE_UNAVAILABLE",
  "INTERNAL_ERROR", "NETWORK_ERROR", "TIMEOUT",
] as const;
export type ErrorCode = (typeof errorCodes)[number];

const fieldError = z.object({ field: z.string(), message: z.string() });
export type FieldError = z.infer<typeof fieldError>;

/** Unknown codes from a newer API become INTERNAL_ERROR instead of breaking the page. */
const errorBody = z.object({
  code: z.enum(errorCodes).catch("INTERNAL_ERROR"),
  message: z.string().catch("Something went wrong"),
  fieldErrors: z.array(fieldError).nullish(),
  details: z.record(z.string(), z.unknown()).nullish(),
  traceId: z.string().nullish(),
});

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: ErrorCode,
    message: string,
    readonly fieldErrors: FieldError[] = [],
    readonly details: Record<string, unknown> = {},
    readonly traceId?: string,
    /** Seconds the server asks to wait before the same call is sent again. */
    readonly retryAfter?: number,
  ) {
    super(message);
    this.name = "ApiError";
  }

  get retryable(): boolean {
    return this.status >= 500 || ["CONCURRENT_MODIFICATION", "NETWORK_ERROR", "TIMEOUT"].includes(this.code);
  }
}

const codeByStatus: Partial<Record<number, ErrorCode>> = {
  401: "UNAUTHORIZED", 403: "FORBIDDEN", 404: "RESOURCE_NOT_FOUND", 429: "RATE_LIMITED", 503: "SERVICE_UNAVAILABLE",
};

export function toApiError(status: number, payload: unknown, retryAfter?: number): ApiError {
  const parsed = errorBody.safeParse(payload);
  const known = parsed.success && typeof payload === "object" && payload !== null && "code" in payload;
  if (!known) return new ApiError(status, codeByStatus[status] ?? "INTERNAL_ERROR", "Something went wrong", [], {}, undefined, retryAfter);
  const b = parsed.data;
  return new ApiError(status, b.code, b.message, b.fieldErrors ?? [], b.details ?? {}, b.traceId ?? undefined, retryAfter);
}

/** What to tell a person. The API's own sentence is used only where it is written for them. */
export function errorText(error: unknown): string {
  if (!(error instanceof ApiError)) return "Something went wrong. Try again.";
  switch (error.code) {
    case "NETWORK_ERROR": return "You appear to be offline. Check your connection and try again.";
    case "TIMEOUT": return "That took too long. Try again.";
    case "RATE_LIMITED": return "Too many requests. Wait a minute, then try again.";
    case "SERVICE_UNAVAILABLE": return "This part of the shop is busy. Try again shortly.";
    case "INSUFFICIENT_STOCK": return "There is not enough stock left for that quantity.";
    case "CONCURRENT_MODIFICATION": return "This was changed somewhere else. Check the latest version and try again.";
    case "FORBIDDEN": return "Your account is not allowed to do that in this shop.";
    case "UNAUTHORIZED": return "Sign in to continue.";
    case "INTERNAL_ERROR": case "METHOD_NOT_ALLOWED": case "NOT_ACCEPTABLE":
      return error.traceId ? `Something went wrong. Reference: ${error.traceId}` : "Something went wrong. Try again.";
    default: return error.message;
  }
}
