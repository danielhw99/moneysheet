package com.danielhw99.banner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.danielhw99.banner.api.BannerDtos;
import com.danielhw99.banner.api.BannerDtos.Input;
import com.danielhw99.banner.api.BannerDtos.Target;
import com.danielhw99.banner.api.BannerDtos.Update;
import com.danielhw99.banner.service.BannerService;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.server.servlet.context.ServletWebServerInitializedEvent;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "spring.jpa.hibernate.ddl-auto=validate","spring.flyway.enabled=false","server.servlet.session.cookie.secure=false","moneysheet.banners.enabled=true"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers=BannerIntegrationTest.Database.class)
@Import(BannerIntegrationTest.EphemeralAdminConnector.class)
class BannerIntegrationTest {
    static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("banner_test")
        .withCreateContainerCmdModifier(command->command.getHostConfig().withPortBindings(new com.github.dockerjava.api.model.PortBinding(
                com.github.dockerjava.api.model.Ports.Binding.bindIp("127.0.0.1"),com.github.dockerjava.api.model.ExposedPort.tcp(3306))));
    static Path storage;
    static int adminPort;
    @TestConfiguration(proxyBeanMethods=false)
    static class EphemeralAdminConnector {
        @Bean org.apache.catalina.connector.Connector testAdminConnector() throws java.net.UnknownHostException {
            var connector=new org.apache.catalina.connector.Connector(TomcatServletWebServerFactory.DEFAULT_PROTOCOL);
            connector.setPort(0);connector.setThrowOnFailure(true);
            ((org.apache.coyote.AbstractProtocol<?>)connector.getProtocolHandler()).setAddress(java.net.InetAddress.getByName("127.0.0.1"));
            return connector;
        }
        @Bean WebServerFactoryCustomizer<TomcatServletWebServerFactory> ephemeralConnector(org.apache.catalina.connector.Connector testAdminConnector) {
            return factory->factory.addAdditionalConnectors(testAdminConnector);
        }
        @Bean ApplicationListener<ServletWebServerInitializedEvent> actualAdminPort(org.apache.catalina.connector.Connector testAdminConnector,BannerProperties properties) {
            return event->{
                adminPort=testAdminConnector.getLocalPort();
                if(adminPort<=0) throw new IllegalStateException("Test admin connector did not bind");
                properties.setAdminPort(adminPort);
            };
        }
    }
    static class Database implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        public void initialize(ConfigurableApplicationContext context) {
            MYSQL.start();
            Flyway.configure().dataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()).cleanDisabled(true).createSchemas(false).load().migrate();
            try {storage=Files.createTempDirectory("banner-integration-");}
            catch(java.io.IOException error) {throw new IllegalStateException(error);}
            TestPropertyValues.of("spring.datasource.url="+MYSQL.getJdbcUrl(),"spring.datasource.username="+MYSQL.getUsername(),
                    "spring.datasource.password="+MYSQL.getPassword(),"moneysheet.banners.admin-port=0","moneysheet.banners.storage-root="+storage).applyTo(context);
        }
    }
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;
    @Autowired BannerService service;
    @Autowired JsonMapper json;
    @Autowired PlatformTransactionManager transactions;
    static final String PASSWORD="Banner-test-123!";
    User user(boolean admin) {
        String email=UUID.randomUUID()+"@example.invalid";
        var user=new User(email,email,UUID.randomUUID().toString(),encoder.encode(PASSWORD),"v1",LocalDateTime.now());
        user.verifyEmail();user=users.saveAndFlush(user);
        if(admin) jdbc.update("INSERT INTO admin_memberships(user_id,active,granted_at) VALUES(?,b'1',UTC_TIMESTAMP(6))",user.getId());
        return user;
    }
    MockHttpSession login(User user) throws Exception {
        var session=(MockHttpSession)mvc.perform(get("/api/v1/auth/csrf")).andReturn().getRequest().getSession(false);
        mvc.perform(post("/api/v1/auth/login").session(session).with(csrf()).contentType("application/json")
                .content(json.writeValueAsString(java.util.Map.of("email",user.getEmail(),"password",PASSWORD)))).andExpect(status().isOk());return session;
    }
    <T extends AbstractMockHttpServletRequestBuilder<T>> T internal(T request) {return request.with(r->{r.setLocalPort(adminPort);return r;});}
    Input input() {return new Input("앱 소개","설명","머니시트 배너","announcement",List.of("home","daily"),10,null,null,new Target("install",null,null,null));}
    MockMultipartFile image(Color color) throws Exception {
        var picture=new BufferedImage(80,20,BufferedImage.TYPE_INT_RGB);var graphics=picture.createGraphics();graphics.setColor(color);graphics.fillRect(0,0,80,20);graphics.dispose();
        var bytes=new ByteArrayOutputStream();javax.imageio.ImageIO.write(picture,"png",bytes);picture.flush();
        return new MockMultipartFile("file","original.png","image/png",bytes.toByteArray());
    }
    MockMultipartFile data(Object data) {return new MockMultipartFile("data","","application/json",json.writeValueAsBytes(data));}
    Update update(long version,String title,boolean enabled) {var i=input();return new Update(version,enabled,title,i.description(),i.imageAlt(),i.kind(),i.placements(),i.displayOrder(),i.startsAt(),i.endsAt(),i.target());}
    @org.junit.jupiter.api.BeforeEach void resetBanners() {
        // This initializer owns a disposable Testcontainers DB, never a development/production database.
        jdbc.update("UPDATE banners SET enabled=b'0'");
    }
    @Test void colorPersistsThroughEditingPublicationAuditAndLegacyReplay() throws Exception {
        var actor=user(true);var i=input();String key=UUID.randomUUID().toString();
        var draft=service.create(actor.getId(),key,i,null);
        assertThat(draft.backgroundColor()).isEqualTo("#fff4df");
        var legacy=(tools.jackson.databind.node.ObjectNode)json.valueToTree(new com.danielhw99.banner.service.BannerPolicy(new BannerProperties()).validate(i));legacy.remove("backgroundColor");
        var canonical=new java.util.TreeMap<String,Object>();canonical.put("data",legacy);canonical.put("fileSha256","");
        var expected=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(canonical)));
        assertThat(jdbc.queryForObject("SELECT request_hash FROM write_requests WHERE user_id=? AND request_key=?",String.class,actor.getId(),key)).isEqualTo(expected);
        assertThat(service.create(actor.getId(),key,i,null).id()).isEqualTo(draft.id());
        var saved=service.save(actor.getId(),draft.id().value(),new Update(draft.version(),false,i.title(),i.description(),i.imageAlt(),i.kind(),i.placements(),i.displayOrder(),null,null,i.target(),"#AABBCC"),image(Color.BLUE));
        assertThat(service.read(draft.id().value()).backgroundColor()).isEqualTo("#aabbcc");
        service.visibility(actor.getId(),draft.id().value(),new BannerDtos.Visibility(saved.version(),true));
        mvc.perform(get("/api/v1/banners").param("placement","home")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].backgroundColor").value("#aabbcc"));
        assertThat(json.readTree(service.changes(draft.id().value(),null,20).items().getFirst().snapshot()).get("backgroundColor").asString()).isEqualTo("#aabbcc");
        assertThatThrownBy(()->jdbc.update("UPDATE banners SET background_color='invalid' WHERE id=?",draft.id().value())).isInstanceOf(org.springframework.dao.DataAccessException.class).hasRootCauseInstanceOf(java.sql.SQLException.class).hasMessageContaining("ck_banner_background_color");
    }
    @Test void publicReadButAdminRequiresInternalPortRoleAndCsrf() throws Exception {
        mvc.perform(get("/api/v1/banners").param("placement","home")).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(get("/api/v1/banners").param("placement","other")).andExpect(status().isBadRequest());
        var admin=login(user(true));var regular=login(user(false));
        mvc.perform(get("/api/v1/admin/me").session(admin).header("X-Forwarded-Port",Integer.toString(adminPort))).andExpect(status().isNotFound());
        mvc.perform(internal(get("/api/v1/admin/me").session(regular))).andExpect(status().isForbidden());
        mvc.perform(internal(get("/api/v1/admin/me").session(admin))).andExpect(status().isOk()).andExpect(jsonPath("$.permissions[1]").value("banners:write"));
        mvc.perform(internal(multipart("/api/v1/admin/banners").file(data(input())).session(admin))).andExpect(status().isForbidden());
    }
    @Test void draftPublishEtagDisableAndArchivedAudit() throws Exception {
        var actor=user(true);var session=login(actor);
        var created=mvc.perform(internal(multipart("/api/v1/admin/banners").file(data(input())).file(image(Color.BLUE)).session(session).with(csrf())))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("draft")).andReturn();
        String id=json.readTree(created.getResponse().getContentAsString()).get("id").asString();
        mvc.perform(get("/api/v1/banners/"+id+"/image")).andExpect(status().isNotFound());
        mvc.perform(internal(patch("/api/v1/admin/banners/"+id+"/visibility").session(session).with(csrf()).contentType("application/json").content("{\"version\":1,\"enabled\":true}")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("live"));
        var response=mvc.perform(get("/api/v1/banners/"+id+"/image")).andExpect(status().isOk()).andReturn().getResponse();
        String etag=response.getHeader("ETag");
        mvc.perform(get("/api/v1/banners/"+id+"/image").header("If-None-Match",etag)).andExpect(status().isNotModified());
        var saved=service.visibility(actor.getId(),Long.parseLong(id),new BannerDtos.Visibility(2L,false));
        mvc.perform(get("/api/v1/banners/"+id+"/image").header("If-None-Match",etag)).andExpect(status().isNotFound());
        mvc.perform(internal(delete("/api/v1/admin/banners/"+id).param("version",Long.toString(saved.version())).session(session).with(csrf()))).andExpect(status().isNoContent());
        mvc.perform(internal(get("/api/v1/admin/banners/"+id).session(session))).andExpect(status().isNotFound());
        mvc.perform(internal(get("/api/v1/admin/banners/"+id+"/changes").session(session))).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].action").value("archived"));
    }
    @Test void atomicImageEditRollbackAndStaleVersionKeepOriginal() throws Exception {
        var actor=user(true);var draft=service.create(actor.getId(),null,input(),image(Color.BLUE));long id=draft.id().value();
        var live=service.visibility(actor.getId(),id,new BannerDtos.Visibility(1L,true));byte[] original=service.image(id,true).bytes();
        long count;
        try(var paths=Files.list(storage)) {count=paths.count();}
        new TransactionTemplate(transactions).executeWithoutResult(tx->{
            try {service.save(actor.getId(),id,update(live.version(),"변경",true),image(Color.RED));} catch(Exception error) {throw new IllegalStateException(error);}
            tx.setRollbackOnly();
        });
        assertThat(service.read(id).title()).isEqualTo(input().title());
        assertThat(service.image(id,true).bytes()).containsExactly(original);
        try(var paths=Files.list(storage)) {assertThat(paths.count()).isEqualTo(count);}
        assertThatThrownBy(()->service.save(actor.getId(),id,update(1L,"충돌",true),image(Color.RED))).isInstanceOf(ApiException.class);
        var session=login(actor);
        mvc.perform(internal(multipart("/api/v1/admin/banners/"+id).file(data(update(live.version(),"새 제목",true))).file(image(Color.RED))
                .with(r->{r.setMethod("PUT");return r;}).session(session).with(csrf())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("새 제목"));
        assertThat(service.image(id,true).bytes()).isNotEqualTo(original);
    }
    @Test void creationReplayDoesNotDuplicateFilesAndRejectsChangedContent() throws Exception {
        var actor=user(true);String key=UUID.randomUUID().toString();
        var created=service.create(actor.getId(),key,input(),image(Color.BLUE));
        long count;try(var paths=Files.list(storage)) {count=paths.count();}
        assertThat(service.create(actor.getId(),key,input(),image(Color.BLUE)).id()).isEqualTo(created.id());
        try(var paths=Files.list(storage)) {assertThat(paths.count()).isEqualTo(count);}
        assertThatThrownBy(()->service.create(actor.getId(),key,input(),image(Color.RED))).isInstanceOf(ApiException.class);
    }
    @Test void schedulesHalfOpenCapacityAndMissingImageAreEnforced() throws Exception {
        var actor=user(true);var draft=service.create(actor.getId(),null,input(),null);
        assertThatThrownBy(()->service.visibility(actor.getId(),draft.id().value(),new BannerDtos.Visibility(1L,true))).isInstanceOf(ApiException.class);
        var start=OffsetDateTime.now(java.time.ZoneOffset.UTC).plusDays(2).withNano(0);var boundary=start.plusDays(1);
        var scheduled=new Input("예약","","예약 배너","announcement",List.of("home"),0,start,boundary,input().target());
        for(int i=0;i<10;i++) {
            var created=service.create(actor.getId(),null,scheduled,image(Color.BLUE));service.visibility(actor.getId(),created.id().value(),new BannerDtos.Visibility(1L,true));
        }
        var overflow=service.create(actor.getId(),null,scheduled,image(Color.RED));
        assertThatThrownBy(()->service.visibility(actor.getId(),overflow.id().value(),new BannerDtos.Visibility(1L,true))).isInstanceOf(ApiException.class);
        var adjacent=new Input("다음 예약","","배너","announcement",List.of("home"),0,boundary,boundary.plusDays(1),input().target());
        var next=service.create(actor.getId(),null,adjacent,image(Color.RED));service.visibility(actor.getId(),next.id().value(),new BannerDtos.Visibility(1L,true));
        assertThat(service.published("home").items()).isEmpty();
        assertThat(service.published("home").nextChangeAt()).isEqualTo(start.toInstant());
        assertThat(service.read(next.id().value()).status()).isEqualTo("scheduled");
    }
    @Test void unknownCreateFieldsAndRevokedMembershipAreDenied() throws Exception {
        var actor=user(true);var session=login(actor);
        String bad=json.writeValueAsString(input());bad=bad.substring(0,bad.length()-1)+",\"enabled\":true}";
        mvc.perform(internal(multipart("/api/v1/admin/banners").file(new MockMultipartFile("data","","application/json",bad.getBytes(java.nio.charset.StandardCharsets.UTF_8))).session(session).with(csrf())))
                .andExpect(status().isBadRequest());
        jdbc.update("UPDATE admin_memberships SET active=b'0' WHERE user_id=?",actor.getId());
        mvc.perform(internal(get("/api/v1/admin/me").session(session))).andExpect(status().isForbidden());
    }
    @Test void concurrentPublishCannotExceedPlacementCapacity() throws Exception {
        var a=user(true);var b=user(true);
        for(int i=0;i<9;i++) {
            var draft=service.create(a.getId(),null,input(),image(Color.BLUE));
            service.visibility(a.getId(),draft.id().value(),new BannerDtos.Visibility(1L,true));
        }
        var draftA=service.create(a.getId(),null,input(),image(Color.BLUE));
        var draftB=service.create(b.getId(),null,input(),image(Color.RED));
        var start=new java.util.concurrent.CountDownLatch(1);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first=pool.submit(()->publishAfter(start,a.getId(),draftA.id().value()));
            var second=pool.submit(()->publishAfter(start,b.getId(),draftB.id().value()));start.countDown();
            assertThat(List.of(first.get(15,java.util.concurrent.TimeUnit.SECONDS),second.get(15,java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true,false);
        }
        assertThat(service.published("home").items()).hasSize(10);
    }
    private boolean publishAfter(java.util.concurrent.CountDownLatch start,long actor,long id) throws Exception {
        start.await();try {service.visibility(actor,id,new BannerDtos.Visibility(1L,true));return true;}
        catch(ApiException conflict) {assertThat(conflict.getErrorCode()).isEqualTo(com.danielhw99.common.error.ErrorCode.CONFLICT);return false;}
    }
    @Test void missingFileCannotReturn304AndInternalConnectorActuallyListens() throws Exception {
        var actor=user(true);var draft=service.create(actor.getId(),null,input(),image(Color.BLUE));
        service.visibility(actor.getId(),draft.id().value(),new BannerDtos.Visibility(1L,true));
        var id=draft.id().value();String etag="\""+draft.image().checksum()+"\"";
        String key=jdbc.queryForObject("SELECT storage_key FROM banner_images WHERE id=?",String.class,draft.image().id().value());
        Files.delete(storage.resolve(key));
        mvc.perform(get("/api/v1/banners/"+id+"/image").header("If-None-Match",etag)).andExpect(status().isNotFound());
        try(var client=java.net.http.HttpClient.newHttpClient()) {
            var request=java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:"+adminPort+"/api/v1/admin/me")).GET().build();
            assertThat(client.send(request,java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(401);
        }
    }
    @Test void imageLessDraftPutAndInvalidDeleteVersionReturnContractResponses() throws Exception {
        var actor=user(true);var session=login(actor);var draft=service.create(actor.getId(),null,input(),null);long id=draft.id().value();
        mvc.perform(internal(multipart("/api/v1/admin/banners/"+id).file(data(update(1L,"이미지 없는 초안",false)))
                .with(r->{r.setMethod("PUT");return r;}).session(session).with(csrf())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.image").isEmpty()).andExpect(jsonPath("$.version").value(2));
        mvc.perform(internal(delete("/api/v1/admin/banners/"+id).param("version","0").session(session).with(csrf())))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
        mvc.perform(internal(delete("/api/v1/admin/banners/"+id).param("version","2").session(session).with(csrf())))
                .andExpect(status().isNoContent());
    }
    @Test void creationReplayAfterArchiveReturnsOriginalIdAndKeepsGeneralRead404() throws Exception {
        var actor=user(true);String key=UUID.randomUUID().toString();var draft=service.create(actor.getId(),key,input(),null);
        service.archive(actor.getId(),draft.id().value(),draft.version());
        var replay=service.create(actor.getId(),key,input(),null);
        assertThat(replay.id()).isEqualTo(draft.id());assertThat(replay.status()).isEqualTo("archived");
        assertThatThrownBy(()->service.read(replay.id().value())).isInstanceOf(ApiException.class);
    }
}
