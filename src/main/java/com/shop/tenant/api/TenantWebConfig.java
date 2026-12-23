package com.shop.tenant.api;

import com.shop.common.security.ErrorWriter;
import com.shop.tenant.application.TenantProperties;
import com.shop.tenant.application.TenantResolver;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TenantProperties.class)
class TenantWebConfig {

  @Bean
  FilterRegistrationBean<TenantFilter> tenantFilter(TenantResolver tenants, ErrorWriter errors) {
    var registration = new FilterRegistrationBean<>(new TenantFilter(tenants, errors));
    registration.setOrder(SecurityProperties.DEFAULT_FILTER_ORDER - 10);
    return registration;
  }
}
