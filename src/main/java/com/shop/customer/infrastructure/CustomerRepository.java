package com.shop.customer.infrastructure;

import com.shop.customer.domain.Customer;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

  /** Race-safe: two first requests of the same user end up with one row. */
  @Transactional
  @Query(value = """
      INSERT INTO customers (tenant_id, keycloak_id, email) VALUES (:tenant, :kc, :email)
      ON CONFLICT (tenant_id, keycloak_id) DO UPDATE SET email = EXCLUDED.email, updated_at = now()
      RETURNING id""", nativeQuery = true)
  Long upsertAndGetId(@Param("tenant") UUID tenantId, @Param("kc") UUID keycloakId, @Param("email") String email);
}
