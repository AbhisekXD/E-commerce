const rupees = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", minimumFractionDigits: 0, maximumFractionDigits: 2 });
const compact = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", notation: "compact", maximumFractionDigits: 1 });
const count = new Intl.NumberFormat("en-IN");
// A fixed zone keeps server and browser output the same.
const zone = "Asia/Kolkata";
const day = new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", year: "numeric", timeZone: zone });
const dayTime = new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", hour: "numeric", minute: "2-digit", timeZone: zone });
const shortDay = new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", timeZone: "UTC" });

/** Whole rupees without paise, otherwise always two digits (₹499, ₹499.50). */
export const money = (n: number) => (Number.isInteger(n) ? rupees.format(n) : rupees.format(n).replace(/\.(\d)$/, ".$10"));
export const moneyCompact = (n: number) => compact.format(n);
export const number = (n: number) => count.format(n);
export const date = (iso: string) => day.format(new Date(iso));
export const dateTime = (iso: string) => dayTime.format(new Date(iso));
/** For calendar days such as 2026-12-23, which carry no time zone. */
export const calendarDay = (isoDay: string) => shortDay.format(new Date(`${isoDay}T00:00:00Z`));

export const priceRange = (min: number, max: number) => (min === max ? money(min) : `From ${money(min)}`);
export const percentOff = (price: number, mrp: number | null) => (mrp && mrp > price ? Math.floor(((mrp - price) / mrp) * 100) : 0);
export const plural = (n: number, one: string, many = `${one}s`) => `${count.format(n)} ${n === 1 ? one : many}`;

/** "Kurta, M / Red", or just "Kurta" for a product that comes in one form. */
export const listed = (...parts: string[]) => parts.filter(Boolean).join(", ");
