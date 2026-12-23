package com.shop.tenant.application;

import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Runs background work once per shop, with that shop bound, so Row-Level Security also covers jobs. */
@Component
@RequiredArgsConstructor
@Slf4j
public class TenantTasks {

  private final JdbcClient jdbc;

  /** Includes suspended shops: their open orders still have to be closed. One failing shop does not stop the rest. */
  public void forEachShop(String task, Runnable work) {
    for (UUID id : jdbc.sql("SELECT id FROM tenants ORDER BY id").query(UUID.class).list()) {
      try {
        TenantContext.runAs(new TenantId(id), work);
      } catch (RuntimeException e) {
        log.error("Task {} failed for shop {}", task, id, e); // tried again on the next run
      }
    }
  }
}
