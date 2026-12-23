package com.shop.common.bloom;

import java.util.Collection;

/** Answers "definitely not here" without a database query. Works on the current tenant's values. */
public interface MembershipFilter {

  /** False only when the value was certainly never added. */
  boolean mightContain(String value);

  void add(Collection<String> values);

  /** Until this is called for a tenant, every answer is "maybe". */
  void markReady();

  boolean isReady();
}
