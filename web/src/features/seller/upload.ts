import { ApiError } from "@/shared/api/errors";
import { http } from "@/shared/api/http";
import type { UploadTicket } from "@/shared/api/types";

export const IMAGE_TYPES = ["image/jpeg", "image/png", "image/webp", "image/avif"];
export const MAX_BYTES = 10 * 1024 * 1024;

export function fileProblem(file: Pick<File, "type" | "size">): string | null {
  if (!IMAGE_TYPES.includes(file.type)) return "Use a JPEG, PNG, WebP or AVIF photo.";
  if (file.size > MAX_BYTES) return "Use a photo smaller than 10 MB.";
  return file.size === 0 ? "This file is empty." : null;
}

/** The photo goes straight to storage with a short-lived link; the API only hands out the link and confirms. */
export async function uploadImage(productId: number, file: File, optionValueId: number | null): Promise<{ id: number; url: string }> {
  const ticket = await http<UploadTicket>("/api/admin/media/upload-url", {
    method: "POST", body: { productId, fileName: file.name, contentType: file.type, size: file.size },
  });
  // The link is signed for exactly these headers. set() replaces whatever the case of the name; a plain object would send the type twice.
  const headers = new Headers({ "Content-Type": file.type });
  for (const [name, value] of Object.entries(ticket.headers ?? {})) headers.set(name, value);
  const res = await fetch(ticket.url, {
    method: "PUT", body: file, headers, signal: AbortSignal.timeout(120_000),
  }).catch(() => null);
  if (!res?.ok) throw new ApiError(res?.status ?? 0, "BUSINESS_RULE_VIOLATION", "The photo could not be uploaded. Try again.");
  return http("/api/admin/media/confirm", {
    method: "POST", timeoutMs: 30_000, body: { productId, key: ticket.key, ...(optionValueId !== null && { optionValueId }) },
  });
}
