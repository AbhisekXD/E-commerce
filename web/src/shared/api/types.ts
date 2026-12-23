/** Mirrors docs/api-contract.md. To be replaced by types generated from the OpenAPI spec. */
export interface Page<T> { items: T[]; page: number; size: number; totalItems: number; totalPages: number; last: boolean }

export interface Shop { id: string; slug: string; name: string; settings: Record<string, unknown> | null }
export interface Category { id: number; name: string }

export type StockStatus = "IN_STOCK" | "LOW_STOCK" | "OUT_OF_STOCK";
export type StockMap = Record<number, StockStatus>;

export interface ProductCard {
  id: number; slug: string; name: string; categoryId: number | null;
  minPrice: number; maxPrice: number; mrp: number | null; imageUrl: string | null; stock: StockStatus | null;
}
export interface OptionValue { id: number; value: string; swatch: string | null }
export interface ProductOption { id: number; name: string; values: OptionValue[] }
export interface Variant { id: number; sku: string; optionValueIds: number[]; price: number; mrp: number | null; stock: StockStatus }
export interface ProductContent {
  description: string | null; attributes: Record<string, string> | null;
  imagesByOptionValue: Record<string, string[]> | null; images: string[] | null;
}
export interface ProductPage {
  id: number; slug: string; name: string; categoryId: number | null; options: ProductOption[]; variants: Variant[];
  defaultVariantId: number | null; content: ProductContent | null;
}

export interface CartLine {
  variantId: number; productId: number; productSlug: string; productName: string; label: string; imageUrl: string | null;
  unitPrice: number; mrp: number | null; quantity: number; lineTotal: number; stock: StockStatus; sellable: boolean;
}
export interface Cart { version: number; lines: CartLine[]; subtotal: number; itemCount: number }

export interface WishlistItem {
  variantId: number; productId: number; productSlug: string; productName: string; label: string; imageUrl: string | null;
  price: number; mrp: number | null; stock: StockStatus; sellable: boolean; addedAt: string;
}

export interface Address { fullName: string; phone: string; line1: string; line2: string | null; city: string; state: string; pincode: string }
export type OrderStatus = "PENDING_PAYMENT" | "PAID" | "SHIPPED" | "DELIVERED" | "CANCELLED" | "EXPIRED" | "REFUNDED";
export interface OrderLine { variantId: number; productName: string; variantLabel: string; unitPrice: number; quantity: number }
export type PaymentMethod = "COD" | "RAZORPAY";
export interface Order {
  /** paymentMethod is null until a payment is confirmed. */
  id: number; status: OrderStatus; paymentMethod: PaymentMethod | null; total: number; currency: string; lines: OrderLine[];
  shippingAddress: Address | null; createdAt: string;
}
export interface PaymentStart {
  paymentId: number; method: PaymentMethod; gatewayRef: string | null; clientSecret: string | null;
  publicKey: string | null; amountMinor: number; currency: string;
}
export interface Notification { id: number; title: string; link: string | null; read: boolean; createdAt: string }

export interface AdminProductRow {
  id: number; slug: string; name: string; categoryId: number | null; active: boolean; version: number; minPrice: number | null;
  maxPrice: number | null; imageUrl: string | null; variantCount: number; totalStock: number;
}
export interface AdminVariant {
  id: number; sku: string; label: string; optionValueIds: number[]; price: number; mrp: number | null; active: boolean; stock: number; version: number;
}
export interface ImageRef { id: number; optionValueId: number | null; url: string }
export interface AdminProduct {
  id: number; slug: string; name: string; categoryId: number | null; active: boolean; version: number;
  options: ProductOption[]; variants: AdminVariant[]; description: string | null; attributes: Record<string, string> | null; images: ImageRef[];
}
export interface InventoryRow {
  variantId: number; productId: number; productName: string; label: string; sku: string; available: number; reserved: number; status: StockStatus;
}
export interface UploadTicket { url: string; headers: Record<string, string> | null; key: string }
export interface AdminOrder extends Order { customerEmail: string }
export interface SellerSummary {
  ordersToday: number; revenueToday: number; pendingOrders: number; lowStockVariants: number;
  revenueByDay: { date: string; revenue: number; orders: number }[];
}

export type Plan = "BASIC" | "PRO" | "ENTERPRISE";
export interface PlatformShop { id: string; slug: string; name: string; status: string; plan: Plan; createdAt: string }
export interface PlatformSummary { shops: number; activeShops: number; ordersToday: number; revenueToday: number }
