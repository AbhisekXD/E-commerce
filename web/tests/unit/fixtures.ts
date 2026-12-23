import type { Cart, CartLine, Order, ProductPage } from "@/shared/api/types";

/** L/Red, M/Red, L/Blue. There is no M/Blue. */
export const tshirt: ProductPage = {
  id: 501, slug: "classic-t-shirt", name: "Classic T-shirt", categoryId: 3,
  options: [
    { id: 1, name: "Size", values: [{ id: 11, value: "M", swatch: null }, { id: 12, value: "L", swatch: null }] },
    { id: 2, name: "Colour", values: [{ id: 31, value: "Red", swatch: "#d32f2f" }, { id: 32, value: "Blue", swatch: "#1976d2" }] },
  ],
  variants: [
    { id: 5001, sku: "TS-L-RED", optionValueIds: [12, 31], price: 499, mrp: 699, stock: "IN_STOCK" },
    { id: 5002, sku: "TS-M-RED", optionValueIds: [11, 31], price: 499, mrp: 699, stock: "LOW_STOCK" },
    { id: 5003, sku: "TS-L-BLUE", optionValueIds: [12, 32], price: 549, mrp: 699, stock: "IN_STOCK" },
  ],
  defaultVariantId: 5001,
  content: { description: "Combed cotton", attributes: { Fabric: "Cotton" }, images: null, imagesByOptionValue: null },
};
export const line: CartLine = {
  variantId: 5001, productId: 501, productSlug: "classic-t-shirt", productName: "Classic T-shirt", label: "L / Red", imageUrl: null,
  unitPrice: 499.1, mrp: 699, quantity: 1, lineTotal: 499.1, stock: "IN_STOCK", sellable: true,
};
export const cart: Cart = { version: 3, lines: [line], subtotal: 499.1, itemCount: 1 };
export const emptyCart: Cart = { version: 0, lines: [], subtotal: 0, itemCount: 0 };
export const order: Order = {
  id: 77, status: "PENDING_PAYMENT", paymentMethod: null, total: 998, currency: "INR", createdAt: "2026-12-23T10:00:00Z",
  lines: [{ variantId: 5001, productName: "Classic T-shirt", variantLabel: "L / Red", unitPrice: 499, quantity: 2 }],
  shippingAddress: { fullName: "Asha Rao", phone: "9876543210", line1: "12 MG Road", line2: null, city: "Pune", state: "Maharashtra", pincode: "411001" },
};
