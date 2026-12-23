package com.shop.customer.application;

import com.shop.common.tenant.TenantId;

/** Links a newly registered user to a shop in the identity provider. */
public interface ShopMembership {

  /** Fails when the user already belongs to another shop. */
  void join(String subject, TenantId tenant);
}
