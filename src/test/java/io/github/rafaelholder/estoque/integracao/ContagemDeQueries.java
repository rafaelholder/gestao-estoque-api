package io.github.rafaelholder.estoque.integracao;

import javax.sql.DataSource;
import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Envolve o DataSource da aplicação para contar as queries de cada requisição (por thread). */
@TestConfiguration(proxyBeanMethods = false)
class ContagemDeQueries {

  @Bean
  static BeanPostProcessor contadorDeQueries() {
    return new BeanPostProcessor() {
      @Override
      public Object postProcessAfterInitialization(Object bean, String nome) {
        if (bean instanceof DataSource ds && "dataSource".equals(nome)) {
          return ProxyDataSourceBuilder.create(ds).name("app").countQuery().build();
        }
        return bean;
      }
    };
  }
}
