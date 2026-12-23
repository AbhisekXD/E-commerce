package com.shop.payment.api;

import com.shop.common.exception.BusinessException;
import com.shop.payment.application.PaymentService;
import com.shop.payment.domain.PaymentMethod;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Called by payment providers without a login. Nothing is trusted until the signature has been checked. */
@RestController
@RequiredArgsConstructor
class PaymentWebhookController {

  private static final int MAX_BODY = 256 * 1024;

  private final PaymentService payments;

  /** The body is read as bytes because the signature covers exactly what was sent. */
  @PostMapping("/api/payments/webhooks/{shop}/razorpay")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void razorpay(@PathVariable String shop,
      @RequestHeader(name = "X-Razorpay-Signature", required = false) String signature, HttpServletRequest request)
      throws IOException {
    byte[] body = request.getInputStream().readNBytes(MAX_BODY + 1);
    if (body.length > MAX_BODY) {
      throw new BusinessException("Webhook body is too large");
    }
    payments.webhook(shop, PaymentMethod.RAZORPAY, body, signature);
  }
}
