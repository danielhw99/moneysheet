package com.danielhw99.auth.google;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import com.danielhw99.common.error.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
class GoogleCredentialAttemptsTest {
 @Test void boundToSessionSingleUseAndOldCancelDoesNotDestroyNewAttempt(){
  var flows=new GoogleFlowStore(Clock.systemUTC());var attempts=new GoogleCredentialAttempts(flows);var session=new MockHttpSession();
  var old=attempts.begin(session,true);assertThat(old.nonce()).matches("[A-Za-z0-9_-]{43}");assertThat(old.flow().rememberMe()).isTrue();
  assertThatThrownBy(()->attempts.current(new MockHttpSession(),old.flow().id())).isInstanceOf(ApiException.class);
  var next=attempts.begin(session,false);attempts.cancel(session,old.flow().id());assertThat(attempts.current(session,next.flow().id())).isSameAs(next);
  assertThatThrownBy(()->attempts.consume(session,old)).isInstanceOf(ApiException.class);
  attempts.consume(session,next);assertThatThrownBy(()->attempts.consume(session,next)).isInstanceOf(ApiException.class);
 }
 @Test void cancelledExpiredAndOidcReplacedAttemptsAreRejected(){
  var now=Instant.parse("2026-12-17T00:00:00Z");Clock clock=org.mockito.Mockito.mock(Clock.class);org.mockito.Mockito.when(clock.instant()).thenReturn(now);
  var flows=new GoogleFlowStore(clock);var attempts=new GoogleCredentialAttempts(flows);var session=new MockHttpSession();var challenge=attempts.begin(session,false);
  attempts.cancel(session,challenge.flow().id());assertThatThrownBy(()->attempts.current(session,challenge.flow().id())).isInstanceOf(ApiException.class);
  var next=attempts.begin(session,false);flows.begin(session,"login",null,0,false);assertThatThrownBy(()->attempts.current(session,next.flow().id())).isInstanceOf(ApiException.class);
  var expiring=attempts.begin(session,false);org.mockito.Mockito.when(clock.instant()).thenReturn(now.plusSeconds(600));assertThatThrownBy(()->attempts.current(session,expiring.flow().id())).isInstanceOf(ApiException.class);
 }
 @Test void concurrentConsumptionHasExactlyOneWinner()throws Exception{
  var flows=new GoogleFlowStore(Clock.systemUTC());var attempts=new GoogleCredentialAttempts(flows);var session=new MockHttpSession();var challenge=attempts.begin(session,false);var gate=new java.util.concurrent.CountDownLatch(1);var successes=new java.util.concurrent.atomic.AtomicInteger();
  try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)){
   java.util.concurrent.Callable<Void> action=()->{gate.await();try{attempts.consume(session,challenge);successes.incrementAndGet();}catch(ApiException expected){}return null;};var first=executor.submit(action);var second=executor.submit(action);gate.countDown();first.get();second.get();
  }
  assertThat(successes.get()).isEqualTo(1);
 }
 @Test void invalidatedSessionIsRejectedAndCancelIsIdempotent(){
  var attempts=new GoogleCredentialAttempts(new GoogleFlowStore(Clock.systemUTC()));var session=new MockHttpSession();var challenge=attempts.begin(session,false);session.invalidate();assertThatThrownBy(()->attempts.current(session,challenge.flow().id())).isInstanceOf(ApiException.class);attempts.cancel(session,challenge.flow().id());
 }

}
