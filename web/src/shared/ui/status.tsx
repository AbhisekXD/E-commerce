import type { OrderStatus, StockStatus } from "../api/types";
import { Tag, type Tone } from "./feedback";

export const orderLabel: Record<OrderStatus, string> = {
  PENDING_PAYMENT: "Payment pending", PAID: "Paid", SHIPPED: "Shipped", DELIVERED: "Delivered",
  CANCELLED: "Cancelled", EXPIRED: "Expired", REFUNDED: "Refunded",
};
const orderTone: Record<OrderStatus, Tone> = {
  PENDING_PAYMENT: "warn", PAID: "brand", SHIPPED: "brand", DELIVERED: "ok", CANCELLED: "neutral", EXPIRED: "neutral", REFUNDED: "neutral",
};
export const OrderTag = ({ status }: { status: OrderStatus }) => <Tag tone={orderTone[status]}>{orderLabel[status]}</Tag>;

export const stockLabel: Record<StockStatus, string> = { IN_STOCK: "In stock", LOW_STOCK: "Only a few left", OUT_OF_STOCK: "Sold out" };
const stockTone: Record<StockStatus, Tone> = { IN_STOCK: "ok", LOW_STOCK: "warn", OUT_OF_STOCK: "danger" };
export const StockTag = ({ status }: { status: StockStatus }) => <Tag tone={stockTone[status]}>{stockLabel[status]}</Tag>;
