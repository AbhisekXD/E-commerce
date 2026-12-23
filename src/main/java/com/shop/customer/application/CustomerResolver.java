package com.shop.customer.application;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.shop.common.security.AuthPrincipal;
import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import com.shop.common.util.SecurityUtils;
import com.shop.customer.infrastructure.CustomerRepository;
import java.time.Duration;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Port for other modules: the current user's customer id. The first request creates the profile. */
@Service
public class CustomerResolver {

  private record Key(TenantId tenant, String subject, String email) {}

  private final CustomerRepository customers;
  private final TransactionTemplate newTx;
  private final Cache<Key, Long> ids =
      Caffeine.newBuilder().maximumSize(100_000).expireAfterAccess(Duration.ofHours(1)).build();

  CustomerResolver(CustomerRepository customers, PlatformTransactionManager txManager) {
    this.customers = customers;
    this.newTx = new TransactionTemplate(txManager);
    // Own transaction: a rollback in the caller must not leave a cached id without a row.
    this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  public Long currentCustomerId() {
    AuthPrincipal user = SecurityUtils.currentUser();
    var key = new Key(TenantContext.require(), user.subject(), user.email());
    Long known = ids.getIfPresent(key);
    if (known != null) {
      return known;
    }
    Long id = newTx.execute(s ->
        customers.upsertAndGetId(key.tenant().value(), UUID.fromString(key.subject()), key.email()));
    ids.put(key, id);
    return id;
  }
}
