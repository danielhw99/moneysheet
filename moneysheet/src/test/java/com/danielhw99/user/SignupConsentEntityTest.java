package com.danielhw99.user;
import com.danielhw99.user.entity.User;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class SignupConsentEntityTest {
 @Test void legacyUserHasNoInventedTermsOrAgeEvidence() {
  var user=new User("old@example.com","old@example.com","old","hash","v1",LocalDateTime.parse("2026-11-01T00:00:00"));
  assertThat(user.getTermsVersion()).isNull();
  assertThat(user.getTermsAgreedDate()).isNull();
  assertThat(user.getAgeConfirmed()).isNull();
  assertThat(user.getAgeConfirmedDate()).isNull();
  assertThat(user.getPrivacyPolicyVersion()).isEqualTo("v1");
 }
 @Test void recordsNewTermsAndSelfDeclaredAgeAtServerTime() {
  var now=LocalDateTime.parse("2026-12-01T01:02:03");
  var user=new User("new@example.com","new@example.com","new","hash","2026-12-01",now);
  user.recordSignupConfirmations("2026-12-01",now);
  assertThat(user.getTermsVersion()).isEqualTo("2026-12-01");
  assertThat(user.getTermsAgreedDate()).isEqualTo(now);
  assertThat(user.getAgeConfirmed()).isTrue();
  assertThat(user.getAgeConfirmedDate()).isEqualTo(now);
 }
}
