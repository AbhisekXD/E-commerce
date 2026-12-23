package com.shop.platform.infrastructure;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.util.function.Supplier;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Cross-tenant access as {@code shop_platform}, which bypasses Row-Level Security. The DataSource is
 * not a bean, so nothing can inject it by accident; ArchUnit keeps this class inside the platform package.
 */
@Component
public class PlatformDatabase implements DisposableBean {

  private final HikariDataSource dataSource;
  private final JdbcClient jdbc;
  private final TransactionTemplate tx;

  PlatformDatabase(@Value("${spring.datasource.url}") String url,
      @Value("${app.platform.datasource.username}") String username,
      @Value("${app.platform.datasource.password}") String password,
      @Value("${app.platform.datasource.maximum-pool-size:5}") int poolSize) {
    var config = new HikariConfig();
    config.setPoolName("platform");
    config.setJdbcUrl(url);
    config.setUsername(username);
    config.setPassword(password);
    config.setMaximumPoolSize(poolSize);
    config.setMinimumIdle(0);
    config.setInitializationFailTimeout(-1); // the role is created by Flyway, which may still be running
    this.dataSource = new HikariDataSource(config);
    this.jdbc = JdbcClient.create(dataSource);
    this.tx = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
  }

  public JdbcClient jdbc() {
    return jdbc;
  }

  public <T> T inTransaction(Supplier<T> work) {
    return tx.execute(status -> work.get());
  }

  @Override
  public void destroy() {
    dataSource.close();
  }
}
