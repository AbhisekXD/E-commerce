package com.shop.realtime;

/** The message is for our logs; the browser only sees 401. */
class InvalidTicketException extends RuntimeException {

  InvalidTicketException(String reason) {
    super(reason, null, false, false);
  }
}
