export const sorts = { newest: "Newest first", price_asc: "Price, low to high", price_desc: "Price, high to low" } as const;
export type Sort = keyof typeof sorts;
export const toSort = (raw: string | undefined): Sort => (raw && Object.hasOwn(sorts, raw) ? (raw as Sort) : "newest");
