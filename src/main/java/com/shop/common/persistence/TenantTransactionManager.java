package com.shop.common.persistence;

import com.shop.common.domain.TenantEntity;
import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import jakarta.persistence.EntityManagerFactory;
import java.sql.PreparedStatement;
import org.hibernate.Session;
import org.hibernate.exception.JDBCConnectionException;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Puts the current tenant on the connection at the start of every transaction, for Row-Level
 * Security, and on the Hibernate session filter. The setting is transaction-local, so a pooled
 * connection never carries it over.
 */
public class TenantTransactionManager extends JpaTransactionManager {

  private static final long serialVersionUID = 1L;

  public TenantTransactionManager(EntityManagerFactory emf) {
    super(emf);
  }

  @Override
  protected void doBegin(Object transaction, TransactionDefinition definition) {
    TenantId tenant = TenantContext.require(); // before a connection is taken, so a failure leaks nothing
    super.doBegin(transaction, definition);
    try {
      var holder = (EntityManagerHolder) TransactionSynchronizationManager.getResource(obtainEntityManagerFactory());
      Session session = holder.getEntityManager().unwrap(Session.class);
      session.doWork(connection -> {
        try (PreparedStatement ps = connection.prepareStatement("SELECT set_config('app.tenant_id', ?, true)")) {
          ps.setString(1, tenant.toString());
          ps.execute();
        }
      });
      session.enableFilter(TenantEntity.TENANT_FILTER).setParameter(TenantEntity.TENANT_PARAM, tenant.value());
    } catch (JDBCConnectionException e) {
      // Hibernate takes the connection only now, so an exhausted pool shows up here and not in super.doBegin.
      doCleanupAfterCompletion(transaction);
      throw new CannotCreateTransactionException("No database connection for the transaction", e);
    } catch (RuntimeException e) {
      doCleanupAfterCompletion(transaction); // the caller never sees a transaction to clean up itself
      throw e;
    }
  }
}
