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
  putResult(store,session,"reauthenticated",identity,7L,2,false);assertThat(store.result(session,false).owner()).isEqualTo(7L);
  store.begin(session,"link",7L,2,false);assertThat(store.result(session,false)).isNull();
  putResult(store,session,"signup_required",identity,null,0,false);when(clock.instant()).thenReturn(now.plusSeconds(300));assertThat(store.result(session,false)).isNull();
 }
 @Test void resultConsumeIsSingleUse(){var store=new GoogleFlowStore(Clock.systemUTC());var session=new MockHttpSession();putResult(store,session,"error",null,null,0,false);assertThat(store.result(session,true)).isNotNull();assertThat(store.result(session,true)).isNull();}
 @Test void configurationFailsClosedWithoutSecretsAndRejectsRemoteHttp(){
  assertThat(new GoogleProperties(false,null,null,null).enabled()).isFalse();
  assertThatThrownBy(()->new GoogleProperties(true,"id","secret",java.net.URI.create("http://evil.example/api/v1/auth/google/callback"))).isInstanceOf(IllegalArgumentException.class);
  assertThatThrownBy(()->new GoogleProperties(true,"id","secret",java.net.URI.create("https://example.com/wrong"))).isInstanceOf(IllegalArgumentException.class);
  var config=new GoogleProperties(true,"id","secret",java.net.URI.create("http://127.0.0.1:8460/api/v1/auth/google/callback"));assertThat(config.toString()).doesNotContain("secret");
 }

 private static void putResult(GoogleFlowStore store,MockHttpSession session,String status,GoogleIdentity identity,Long owner,long version,boolean remember){
  store.begin(session,"login",owner,version,remember);store.result(session,store.flow(session,true),status,identity,owner,version,remember);
 }

 @Test void cancelledOrReplacedAttemptCannotPublishAResult(){
  var store=new GoogleFlowStore(Clock.systemUTC());var session=new MockHttpSession();store.begin(session,"login",null,0,false);var old=store.flow(session,true);store.clear(session);
  assertThatThrownBy(()->store.result(session,old,"signup_required",null,null,0,false)).isInstanceOf(ApiException.class);assertThat(store.result(session,false)).isNull();
  store.begin(session,"login",null,0,false);var newer=store.flow(session,false);
  assertThatThrownBy(()->store.result(session,old,"signup_required",null,null,0,false)).isInstanceOf(ApiException.class);assertThat(store.flow(session,false)).isEqualTo(newer);
 }
 @Test void authorizationStateCanOnlyConsumeItsIssuingAttempt(){
  var store=new GoogleFlowStore(Clock.systemUTC());var session=new MockHttpSession();store.begin(session,"login",null,0,false);var old=store.flow(session,false);
  var request=new org.springframework.mock.web.MockHttpServletRequest();request.setSession(session);request.setAttribute(GoogleFlowStore.CALLBACK_FLOW,old);
  var response=new org.springframework.mock.web.MockHttpServletResponse();var auth=org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest.authorizationCode().authorizationUri("https://accounts.google.com/o/oauth2/v2/auth").clientId("test").redirectUri("http://127.0.0.1:8460/api/v1/auth/google/callback").state("old-state").build();
  store.saveAuthorizationRequest(auth,request,response);store.begin(session,"login",null,0,false);var newer=store.flow(session,false);request.setParameter("state","old-state");
  assertThat(store.removeAuthorizationRequest(request,response)).isNull();assertThat(store.flow(session,false)).isEqualTo(newer);
  request.setAttribute(GoogleFlowStore.CALLBACK_FLOW,newer);store.saveAuthorizationRequest(org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest.from(auth).state("new-state").build(),request,response);
  assertThat(store.removeAuthorizationRequest(request,response)).isNull();request.setParameter("state","new-state");assertThat(store.removeAuthorizationRequest(request,response)).isNotNull();assertThat(store.removeAuthorizationRequest(request,response)).isNull();
 }

 @Test void gisAttemptCannotStoreOidcAuthorizationAndNewOidcInvalidatesGis(){
  var store=new GoogleFlowStore(Clock.systemUTC());var attempts=new GoogleCredentialAttempts(store);var session=new MockHttpSession();var challenge=attempts.begin(session,false);
  var request=new org.springframework.mock.web.MockHttpServletRequest();request.setSession(session);request.setAttribute(GoogleFlowStore.CALLBACK_FLOW,challenge.flow());
  var auth=org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest.authorizationCode().authorizationUri("https://accounts.google.com/o/oauth2/v2/auth").clientId("test").redirectUri("http://localhost/callback").state("state").build();
  assertThatThrownBy(()->store.saveAuthorizationRequest(auth,request,new org.springframework.mock.web.MockHttpServletResponse())).isInstanceOf(ApiException.class);assertThat(attempts.current(session,challenge.flow().id())).isSameAs(challenge);
  store.begin(session,"login",null,0,false);assertThatThrownBy(()->attempts.current(session,challenge.flow().id())).isInstanceOf(ApiException.class);assertThat(store.flow(session,false).protocol()).isEqualTo(GoogleFlowStore.Protocol.OIDC);
 }
}
