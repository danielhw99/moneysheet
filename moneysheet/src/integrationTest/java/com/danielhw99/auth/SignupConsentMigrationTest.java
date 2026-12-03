package com.danielhw99.auth;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.mysql.MySQLContainer;
import static org.assertj.core.api.Assertions.*;
class SignupConsentMigrationTest {
 @Test void v14KeepsLegacyConsentUnknownAndDoesNotReapply() throws Exception {
  try(var db=new MySQLContainer("mysql:8.4.13").withDatabaseName("signup_consent_migration")
    .withCreateContainerCmdModifier(command->command.getHostConfig().withPortBindings(
     new com.github.dockerjava.api.model.PortBinding(com.github.dockerjava.api.model.Ports.Binding.bindIp("127.0.0.1"),com.github.dockerjava.api.model.ExposedPort.tcp(3306))))) {
   db.start();
   Flyway.configure().dataSource(db.getJdbcUrl(),db.getUsername(),db.getPassword()).target("13").load().migrate();
   try(var c=java.sql.DriverManager.getConnection(db.getJdbcUrl(),db.getUsername(),db.getPassword());var s=c.createStatement()) {
    s.executeUpdate("INSERT INTO users(email,email_key,nickname,password_hash,privacy_policy_version,privacy_agreed_at,created_at,updated_at) VALUES ('legacy@example.com','legacy@example.com','Legacy','hash','v1','2026-11-01 12:34:56',NOW(6),NOW(6))");
   }
   var migration=Flyway.configure().dataSource(db.getJdbcUrl(),db.getUsername(),db.getPassword()).cleanDisabled(true).createSchemas(false).baselineOnMigrate(false).target("14").load();
   assertThat(migration.migrate().migrationsExecuted).isEqualTo(1);
   assertThat(migration.migrate().migrationsExecuted).isZero();migration.validate();
   try(var c=java.sql.DriverManager.getConnection(db.getJdbcUrl(),db.getUsername(),db.getPassword());var s=c.createStatement();var row=s.executeQuery("SELECT * FROM users WHERE email='legacy@example.com'")) {
    assertThat(row.next()).isTrue();
    assertThat(row.getString("privacy_policy_version")).isEqualTo("v1");
    assertThat(row.getTimestamp("privacy_agreed_at").toLocalDateTime()).isEqualTo(java.time.LocalDateTime.parse("2026-11-01T12:34:56"));
    for(String column:java.util.List.of("terms_version","terms_agreed_at","age_confirmed","age_confirmed_at"))assertThat(row.getObject(column)).isNull();
    assertThat(row.next()).isFalse();
   }
  }
 }
}
