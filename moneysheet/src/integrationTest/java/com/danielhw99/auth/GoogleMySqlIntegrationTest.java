package com.danielhw99.auth;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import com.danielhw99.auth.google.GoogleAccountService;
import com.danielhw99.auth.google.GoogleIdentity;
import com.danielhw99.auth.google.GoogleInputs;
import com.danielhw99.auth.dto.LoginInput;
import com.danielhw99.auth.service.LoginService;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.user.service.AccountService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.mysql.MySQLContainer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"spring.jpa.hibernate.ddl-auto=validate","spring.flyway.enabled=false","server.servlet.session.cookie.secure=false","moneysheet.google.enabled=false","server.address=127.0.0.1"})
@org.springframework.context.annotation.Import(VerificationTestSupport.class)
@ContextConfiguration(initializers=GoogleMySqlIntegrationTest.Database.class)
class GoogleMySqlIntegrationTest {
 static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("moneysheet_google_test").withLabel("com.moneysheet.qa","google74")
  .withCreateContainerCmdModifier(command->command.getHostConfig().withPortBindings(new com.github.dockerjava.api.model.PortBinding(com.github.dockerjava.api.model.Ports.Binding.bindIp("127.0.0.1"),new com.github.dockerjava.api.model.ExposedPort(3306))));
 static class Database implements ApplicationContextInitializer<ConfigurableApplicationContext>{
  public void initialize(ConfigurableApplicationContext context){
   MYSQL.start();var old=Flyway.configure().dataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()).cleanDisabled(true).createSchemas(false).target("19").load();old.migrate();
   try(var c=java.sql.DriverManager.getConnection(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());var sql=c.createStatement()){
    sql.executeUpdate("INSERT INTO users(id,email,email_key,nickname,password_hash,privacy_policy_version,privacy_agreed_at,created_at,updated_at,email_verified) VALUES (1,'legacy-google-test@example.invalid','legacy-google-test@example.invalid','Legacy Google Test','legacy-hash','v1',NOW(6),NOW(6),NOW(6),TRUE)");
   }catch(java.sql.SQLException error){throw new IllegalStateException(error);}
   var migrated=Flyway.configure().dataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()).cleanDisabled(true).createSchemas(false).load().migrate();assertThat(migrated.migrationsExecuted).isEqualTo(2);
   TestPropertyValues.of("spring.datasource.url="+MYSQL.getJdbcUrl(),"spring.datasource.username="+MYSQL.getUsername(),"spring.datasource.password="+MYSQL.getPassword()).applyTo(context);
  }
 }
 @org.junit.jupiter.api.AfterAll static void stopMySql(){MYSQL.stop();}
 @Autowired GoogleAccountService google;@Autowired LoginService login;@Autowired AccountService account;@Autowired JdbcTemplate jdbc;
 private GoogleInputs.Signup input(String nickname){return new GoogleInputs.Signup(nickname,true,"2026-12-01",true,"2026-12-01",true,null);}
 @Test void migrationPreservesLegacyPasswordAndGoogleOnlyAccountCanBeDeletedWithItsLinks(){
  assertThat(jdbc.queryForObject("SELECT password_hash FROM users WHERE id=1",String.class)).isEqualTo("legacy-hash");
  var identity=new GoogleIdentity("mysql-signup","google-mysql-test@gmail.com",true);var principal=google.signup(identity,input("Google MySQL Test"));
  assertThat(jdbc.queryForObject("SELECT password_hash IS NULL FROM users WHERE id=?",Boolean.class,principal.userId())).isTrue();
  assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_methods WHERE user_id=?",Integer.class,principal.userId())).isEqualTo(6);
  assertThat(google.signIn(identity).userId()).isEqualTo(principal.userId());
  assertThatThrownBy(()->login.authenticate(new LoginInput(identity.email(),"not-a-password",false))).isInstanceOf(ApiException.class);
  assertThatThrownBy(()->google.unlink(principal.userId(),"not-a-password")).isInstanceOf(ApiException.class);
  account.deleteGoogleAccount(principal.userId(),principal.sessionVersion());
  assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM google_accounts WHERE subject='mysql-signup'",Integer.class)).isZero();
  assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_methods WHERE user_id=?",Integer.class,principal.userId())).isZero();
 }
 @Test void concurrentGoogleSignupCreatesExactlyOneAccountAndLink()throws Exception {
  var identity=new GoogleIdentity("mysql-race","google-mysql-race@gmail.com",true);var start=new CountDownLatch(1);
  Callable<Boolean> action=()->{start.await(5,TimeUnit.SECONDS);try{google.signup(identity,input("Google Race Test"));return true;}catch(ApiException conflict){return false;}};
  try(var pool=Executors.newFixedThreadPool(2)){var one=pool.submit(action);var two=pool.submit(action);start.countDown();assertThat(java.util.List.of(one.get(20,TimeUnit.SECONDS),two.get(20,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);}
  assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM google_accounts WHERE subject='mysql-race'",Integer.class)).isEqualTo(1);
  assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email_key=?",Integer.class,identity.email())).isEqualTo(1);
 }
 @Test void chosenGooglePhotoUsesOurAvatarStorageAndIsDeletedOnWithdrawal()throws Exception {
  var source=new java.awt.image.BufferedImage(4,4,java.awt.image.BufferedImage.TYPE_INT_RGB);var output=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(source,"png",output);
  byte[] image=new com.danielhw99.user.service.AvatarNormalizer().normalize(output.toByteArray(),"image/png");
  var identity=new GoogleIdentity("mysql-profile","google-mysql-profile@gmail.com",true,"Google Name",image);
  var input=new GoogleInputs.Signup("Edited Name",true,"2026-12-01",true,"2026-12-01",true,null,true);
  var principal=google.signup(identity,input);
  assertThat(jdbc.queryForObject("SELECT nickname FROM users WHERE id=?",String.class,principal.userId())).isEqualTo("Edited Name");
  assertThat(jdbc.queryForObject("SELECT avatar_version FROM users WHERE id=?",String.class,principal.userId())).hasSize(32);
  assertThat(jdbc.queryForObject("SELECT image_data FROM user_profile_images WHERE user_id=?",byte[].class,principal.userId())).containsExactly(image);
  account.deleteGoogleAccount(principal.userId(),principal.sessionVersion());
  assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_profile_images WHERE user_id=?",Integer.class,principal.userId())).isZero();
 }
}
