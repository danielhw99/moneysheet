package com.danielhw99.auth;

import org.flywaydb.core.Flyway;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.mysql.MySQLContainer;

/** One container per application context; never shares the legacy-auth seed database. */
public final class PasswordResetTestDatabase implements ApplicationContextInitializer<ConfigurableApplicationContext> {
 private final MySQLContainer mysql=new MySQLContainer("mysql:8.4.13").withDatabaseName("moneysheet_reset_test")
  .withCreateContainerCmdModifier(command->command.getHostConfig().withPortBindings(
   new com.github.dockerjava.api.model.PortBinding(com.github.dockerjava.api.model.Ports.Binding.bindIp("127.0.0.1"),
    com.github.dockerjava.api.model.ExposedPort.tcp(3306))));
 @Override public void initialize(ConfigurableApplicationContext context){
  mysql.start();
  Flyway.configure().dataSource(mysql.getJdbcUrl(),mysql.getUsername(),mysql.getPassword())
   .cleanDisabled(true).createSchemas(false).baselineOnMigrate(false).load().migrate();
  TestPropertyValues.of("spring.datasource.url="+mysql.getJdbcUrl(),"spring.datasource.username="+mysql.getUsername(),
   "spring.datasource.password="+mysql.getPassword(),"spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver").applyTo(context);
 }
}
