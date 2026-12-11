package com.danielhw99.auth.google;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import com.danielhw99.common.error.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
class GoogleFlowStoreTest {
 @Test void flowIsBoundToSessionExpiresAndIsConsumedOnce(){
  Clock clock=mock(Clock.class);Instant now=Instant.parse("2026-12-11T00:00:00Z");when(clock.instant()).thenReturn(now);
  var store=new GoogleFlowStore(clock);var session=new MockHttpSession();store.begin(session,"login",null,0,true);
  assertThatThrownBy(()->store.flow(new MockHttpSession(),false)).isInstanceOf(ApiException.class);
  assertThat(store.flow(session,false).rememberMe()).isTrue();assertThat(store.flow(session,true).purpose()).isEqualTo("login");
  assertThatThrownBy(()->store.flow(session,true)).isInstanceOf(ApiException.class);
  store.begin(session,"login",null,0,false);when(clock.instant()).thenReturn(now.plusSeconds(600));
  assertThatThrownBy(()->store.flow(session,true)).isInstanceOf(ApiException.class);
 }
 @Test void pendingSignupAndReauthenticationExpireAndNewFlowClearsProof(){
  Clock clock=mock(Clock.class);Instant now=Instant.parse("2026-12-11T00:00:00Z");when(clock.instant()).thenReturn(now);
  var store=new GoogleFlowStore(clock);var session=new MockHttpSession();var identity=new GoogleIdentity("subject","person@gmail.com",true,"Name",new byte[]{1,2});
  store.result(session,"reauthenticated",identity,7L,2,false);assertThat(store.result(session,false).owner()).isEqualTo(7L);
  store.begin(session,"link",7L,2,false);assertThat(store.result(session,false)).isNull();
  store.result(session,"signup_required",identity,null,0,false);when(clock.instant()).thenReturn(now.plusSeconds(300));assertThat(store.result(session,false)).isNull();
 }
 @Test void resultConsumeIsSingleUse(){var store=new GoogleFlowStore(Clock.systemUTC());var session=new MockHttpSession();store.result(session,"error",null,null,0,false);assertThat(store.result(session,true)).isNotNull();assertThat(store.result(session,true)).isNull();}
 @Test void configurationFailsClosedWithoutSecretsAndRejectsRemoteHttp(){
  assertThat(new GoogleProperties(false,null,null,null).enabled()).isFalse();
  assertThatThrownBy(()->new GoogleProperties(true,"id","secret",java.net.URI.create("http://evil.example/api/v1/auth/google/callback"))).isInstanceOf(IllegalArgumentException.class);
  assertThatThrownBy(()->new GoogleProperties(true,"id","secret",java.net.URI.create("https://example.com/wrong"))).isInstanceOf(IllegalArgumentException.class);
  var config=new GoogleProperties(true,"id","secret",java.net.URI.create("http://127.0.0.1:8460/api/v1/auth/google/callback"));assertThat(config.toString()).doesNotContain("secret");
 }
}
