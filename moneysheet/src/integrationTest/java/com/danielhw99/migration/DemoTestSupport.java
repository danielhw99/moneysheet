package com.danielhw99.migration;

import com.danielhw99.auth.VerificationTestSupport;
import com.danielhw99.demo.DemoAccountRepository;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.mysql.MySQLContainer;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties={
    "spring.jpa.hibernate.ddl-auto=validate", "spring.flyway.enabled=false",
    "server.servlet.session.cookie.secure=false", "moneysheet.banners.enabled=true",
    "moneysheet.email-change.notifications.enabled=false", "moneysheet.banners.admin-port=0"})
@AutoConfigureMockMvc
@Import(VerificationTestSupport.class)
@ContextConfiguration(initializers=DemoTestSupport.Database.class)
abstract class DemoTestSupport {
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("demo_test")
            .withCreateContainerCmdModifier(command -> command.getHostConfig().withPortBindings(
                new com.github.dockerjava.api.model.PortBinding(com.github.dockerjava.api.model.Ports.Binding.bindIp("127.0.0.1"),
                        com.github.dockerjava.api.model.ExposedPort.tcp(3306))));

    static class Database implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        public void initialize(ConfigurableApplicationContext context) {
            MYSQL.start();
            Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                    .cleanDisabled(true).createSchemas(false).load().migrate();
            TestPropertyValues.of("spring.datasource.url=" + MYSQL.getJdbcUrl(),
                    "spring.datasource.username=" + MYSQL.getUsername(),
                    "spring.datasource.password=" + MYSQL.getPassword()).applyTo(context);
        }
    }

    @org.springframework.test.context.bean.override.mockito.MockitoBean
    com.danielhw99.user.email.EmailChangeMailSender changeMail;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired DemoAccountRepository settings;
    @Autowired PasswordEncoder encoder;
    @Autowired PlatformTransactionManager transactions;
    static final String PASSWORD = "Example-test-95!";
    User demo;

    @BeforeEach void designate() {
        jdbc.update("DELETE FROM demo_account");
        demo = user();
        bind(demo, demo.getEmail());
    }

    User user() {
        String name = UUID.randomUUID().toString();
        String email = name + "@example.com";
        var owner = new User(email, email, name, encoder.encode(PASSWORD), "v1", LocalDateTime.now());
        owner.verifyEmail();
        owner.initializePaymentMethods();
        return users.saveAndFlush(owner);
    }

    void bind(User owner, String email) {
        new TransactionTemplate(transactions).executeWithoutResult(status ->
            jdbc.execute((ConnectionCallback<Void>) connection -> {
                DemoAccess.bind(connection, owner.getId(), email);
                return null;
            }));
    }
}
