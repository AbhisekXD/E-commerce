package com.shop.cart.application.port;

import java.util.SortedMap;

/** What checkout needs from the cart. Quantities are keyed by variant id, ascending. */
public interface CartCheckoutPort {

  SortedMap<Long, Integer> quantities(Long customerId);

  /** Locks the cart, empties it and returns what was in it. Joins the caller's transaction. */
  SortedMap<Long, Integer> takeAll(Long customerId);
}
