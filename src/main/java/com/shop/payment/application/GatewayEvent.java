package com.shop.payment.application;

/**
 * What a gateway says happened to a payment.
 *
 * @param eventId built from signed content, so a replay with changed headers is still recognised
 * @param gatewayRef the reference stored on our payment row
 * @param paymentId the gateway's id of the money movement, needed for refunds
 */
public record GatewayEvent(String eventId, String gatewayRef, String paymentId, Status status, long amountMinor,
    String currency, String reason) {

  public enum Status { CAPTURED, FAILED }
}
