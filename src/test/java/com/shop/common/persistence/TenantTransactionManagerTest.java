package com.shop.common.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import java.sql.SQLException;
import java.util.UUID;
import org.hibernate.Session;
import org.hibernate.exception.JDBCConnectionException;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class TenantTransactionManagerTest {

  @Test
  void anExhaustedPoolIsReportedAsNoTransactionAndLeavesNothingBehind() {
    var emf = mock(EntityManagerFactory.class);
    var em = mock(EntityManager.class);
    var session = mock(Session.class);
    when(emf.createEntityManager()).thenReturn(em);
    when(em.getTransaction()).thenReturn(mock(EntityTransaction.class));
    when(em.unwrap(Session.class)).thenReturn(session);
    when(em.isOpen()).thenReturn(true);
    doThrow(new JDBCConnectionException("pool is empty", new SQLException())).when(session).doWork(any());
    var manager = new TenantTransactionManager(emf);

    TenantContext.runAs(new TenantId(UUID.randomUUID()), () ->
        assertThatThrownBy(() -> manager.getTransaction(new DefaultTransactionDefinition()))
            .isInstanceOf(CannotCreateTransactionException.class)
            .hasCauseInstanceOf(JDBCConnectionException.class));

    verify(em).close();
    assertThat(TransactionSynchronizationManager.hasResource(emf)).isFalse();
    assertThat(TransactionSynchronizationManager.isSynchronizationActive()).isFalse();
  }
}
