package com.shop.payment.domain;

public enum PaymentStatus {
  PENDING,
  CAPTURED,
  FAILED,
  /** Money arrived but not the amount or currency we asked for. Needs a person. */
  MISMATCH,
  REFUND_PENDING,
  REFUNDED
}
