# 비밀번호 복구 API

앱 1.14.2 BE #80의 계약입니다. FE 화면은 FE #144에서 연동합니다.

| 메서드 | 경로 | 입력 | 성공 |
|---|---|---|---|
| POST | /api/v1/auth/password-resets | email | 200 challengeId, expiresAt, resendAfterSeconds |
| POST | /api/v1/auth/password-resets/confirmations | email, challengeId, code | 200 verificationToken, expiresAt |
| POST | /api/v1/auth/password-resets/completion | email, verificationToken, newPassword | 204 |

세 경로는 로그인 없이 사용하며 CSRF가 필수입니다. GET /api/v1/auth/csrf에서 받은 세션과 헤더를 유지합니다. 응답은 no-store입니다.

## 정책

- 주소 앞뒤 공백 제거·소문자 정규화, 기존 로그인과 같은 검증을 적용합니다. 새 비밀번호는 가입과 같은 10~20 Unicode 문자 정책입니다.
- 6자리 인증번호, 발송 요청부터 10분 유효, 재발송60초, 주소당 시간당10회입니다. 확인해도 만료를 연장하지 않습니다. IP 제한은 기존 가입·이메일 변경과 공유하며 발송 시간당10회, 확인·완료 분당30회입니다.
- 현재 challengeId의 오답은5회 제한하며 오류 응답에도 횟수를 커밋합니다. 이전 또는 다른 challengeId는 거부하되 현재 요청의 오답 횟수를 차감하지 않습니다. IP별 확인 요청 제한은 그대로 적용합니다. 재발송은 이전 번호·증명을 폐기하고 재확인은 증명을 교체합니다.
- 가입·이메일 변경과 저장소를 분리합니다. 증명은 현재 계정 ID·검증된 이메일·세션 버전에 결합하며 일회용입니다.
- 사용자 쓰기 잠금 → 복구 행 잠금 순서입니다. 비밀번호 변경·세션 버전 증가·모든 로그인 유지 폐기는 같은 트랜잭션입니다. 기존 기기는 다음 요청에서 거부되며 자동 로그인하지 않습니다. 이메일·닉네임·Google 연결·업무 기록은 유지합니다.
- Google 전용·미가입·미인증 계정에는 메일을 보내지 않습니다. 비밀번호를 생성하지 않습니다.
- 미가입·Google 전용·SMTP 실패도 요청의 상태와 필드 구조는 같습니다. 공통 안내로 “등록된 이메일 계정이라면 인증번호가 발송됩니다. 메일이 오지 않으면 주소와 스팸함을 확인하거나 Google로 로그인해 주세요.”를 사용하고 발송 성공을 단정하지 않습니다.
- 응답 소요 시간이 같다고 보장하지 않습니다. IP·주소 제한을 함께 적용합니다.
- 요청 예약은 짧은 트랜잭션에서 커밋하고 SMTP는 트랜잭션 밖에서 실행해 사용자·복구 행 잠금과 DB 연결을 보유하지 않습니다. 발송 성공 후 별도 트랜잭션에서 같은 challengeId·계정·세션 버전·만료를 재검증한 뒤 코드 해시를 활성화합니다. 오래된 발송 완료는 새 요청을 덮어쓰지 않습니다.
- SMTP 실패는 비밀값 없는 공통 경고만 남기고 사용할 수 있는 코드나 증명을 저장하지 않습니다. 60초 후 다시 요청할 수 있습니다.
- 기존 오류 규격의400 VALIDATION,403 CSRF_INVALID,429 RATE_LIMITED/Retry-After를 사용합니다. 기반 장애의5xx까지 성공으로 바꾸지 않습니다.

## DB와 배포

V23은 password_reset_challenges 테이블만 추가합니다. 코드에는 PasswordEncoder 해시, 증명에는 SHA-256 해시를 사용합니다. 24시간 지난 발송 행은 매시간 정리합니다.

새 BE 배포 전에 별도 승인·백업·V23 적용·검증이 필요합니다. 이 작업은 개발·운영 DB 적용을 포함하지 않습니다.

## 검증

단위 테스트는 정규화·Unicode 경계·비밀값 노출 방지, 만료·오답·재발송·재확인·재사용, SMTP 장애·Google 전용·미가입, 계정 ID/버전 변경과 세션 폐기를 검증합니다. 실제 보안 필터로 익명 접근·CSRF·IP 제한을 확인합니다.

PasswordResetIntegrationTest는 격리 MySQL에서 API 전체 흐름, 기존 세션·로그인 유지 거부, 동시 제출, 오답 횟수 커밋과 V23 매핑을 검증하도록 작성했습니다. 후속 검증에는 SMTP를 지연시킨 동안 단일 연결 풀과 같은 계정 잠금을 다른 작업이 사용할 수 있는지, 이전 challengeId가 새 요청의 오답 횟수를 소모하지 않는지를 포함합니다. 실제 실행 여부는 PR 결과를 확인합니다. 운영 DB나 실제 SMTP를 테스트에 연결하지 않습니다.

통합 테스트 초기화는 기존 AuthIntegrationTest의 legacy 계정 seed를 재사용하지 않고 컨텍스트마다 독립 MySQL 컨테이너에 전체 migration을 적용합니다. PasswordResetIntegrationTest는 연결4개를 허용하고 두 연결이 실제로 확보된 뒤 동시 재설정을 시작합니다. PasswordResetSmtpIntegrationTest는 별도 컨텍스트·별도 DB와 연결1개로 SMTP 대기 중 연결 반환을 검사합니다. 기존 AuthIntegrationTest 초기화·legacy seed·migration 검증은 변경하지 않습니다.
