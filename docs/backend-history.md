# 백엔드 기능별 개발 기록

[프로젝트 소개](../README.md) · [버전별 변경 기록](../CHANGELOG.md)

이 문서는 기존 README에 있던 개발 당시의 기록입니다. 아래의 진행 상태, 예정 버전, 설정 및 적용 순서는 작성 시점 기준입니다. 현재 동작은 해당 버전의 구현과 테스트를 기준으로 확인해 주세요.

## Google 가입·로그인 (개발 중)

기존 이메일 가입/로그인을 유지하면서 서버의 Spring OAuth2 Client로 Google OIDC를 처리합니다. 기능 기본값은 off입니다. API status의 enabled가 true일 때만 FE에 Google 진입을 표시합니다. Google-only 가입은 별도 앱 비밀번호 없이 닉네임·필수 동의·만14세 확인을 받으며, 기존 이메일이 같아도 자동 연결하지 않습니다. 기존 계정 로그인·현재 비밀번호 확인 후 Google을 명시적으로 연결합니다.

- 예정 V20: users.password_hash nullable 및 google_accounts(subject/user 고유 제약, 사용자 삭제 cascade). 애플리케이션 시작은 자동 migrate하지 않습니다.
- 설정: GOOGLE_AUTH_ENABLED(기본false), GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET, GOOGLE_REDIRECT_URI. Secret을 FE/VITE_ 변수·Git·명령행 인수·로그에 넣지 않습니다.
- 개발 redirect: http://127.0.0.1:8460/api/v1/auth/google/callback. 운영은 별도 웹 클라이언트와 서비스 HTTPS callback을 사용합니다.
- Google의 state/nonce·PKCE, 기존 세션/CSRF, 본인 확인·연결 충돌·관리자 접근 경계를 검증합니다. Google 토큰을 FE나 DB에 저장하지 않습니다.
- 주요 API: GET /api/v1/auth/google/status, POST /api/v1/auth/google/start, POST /api/v1/auth/google/signup, POST /api/v1/auth/google/cancel, GET /api/v1/me/authentication-methods, POST /api/v1/me/google-account/unlink, POST /api/v1/me/google-deletion.
- signup 입력: nickname, termsAgreed/termsVersion, privacyAgreed/privacyPolicyVersion, ageConfirmed, 필요 시 verificationToken. Google이 현재 소유를 보증하지 않는 외부 이메일은 앱 이메일 인증을 추가로 받습니다.
- Google-only 탈퇴: purpose=reauth로 Google을 다시 확인하고5분 이내에 별도 탈퇴 요청·동의를 제출합니다. callback 자체는 삭제하지 않습니다. 마지막 로그인 방법 해제는 거부합니다. 기존 비밀번호 계정은 기존 탈퇴 경로를 유지합니다.
- Windows 개발 자격 증명은 moneysheet/scripts/Set-GoogleDevelopmentCredential.ps1에서 직접 입력합니다. 사용자 범위 DPAPI로 GoogleDrive/Git 밖에 암호화 저장하며 다른 PC로 그대로 이동해 사용하지 않습니다. 도구는 DB를 시작하거나 변경하지 않습니다.
- 격리 테스트: GoogleMySqlIntegrationTest는 새 loopback MySQL에서 V19→V20 보존·동시 가입·탈퇴 정리를 검증합니다. GoogleSecurityTest는 실제 보안 필터에서 state/nonce/PKCE와 잘못된 state 거부를 검증하며 실제 Google 로그인 완료를 뜻하지 않습니다.

DB 적용과 운영 활성화는 별도 절차입니다. Google Cloud 설정, 실제 Android/iOS 브라우저·PWA 왕복, 개인정보 고지/동의 버전 대조를 마치기 전에 운영 기능을 켜지 않습니다.


## 이메일 변경 — 1.11.0 대상 (BE #79)

사용자 ID·닉네임·비밀번호·프로필 사진·예산·내역·Google 연결은 보존하고 MoneySheet 로그인/연락용 이메일만 변경합니다. Google 제공 이메일은 별도로 유지하며, 변경한 주소와 같다고 Google 계정을 자동 연결하지 않습니다. API 구현이며 FE 화면 연결은 후속 작업입니다.

| 메서드/경로 | 요청 | 성공 |
|---|---|---|
| POST /api/v1/me/email-change/challenges | newEmail, currentPassword (비밀번호 계정 필수) | 200: challengeId, expiresAt, resendAfterSeconds |
| POST /api/v1/me/email-change/confirmations | challengeId, code (6자리 문자열) | 200: verificationToken, expiresAt |
| PUT /api/v1/me/email | newEmail, verificationToken | 204: 본문 없음, 현재 세션/쿠키 제거 |

- 모든 경로에 로그인 세션과 X-CSRF-TOKEN이 필요하며 민감 응답은 Cache-Control: no-store입니다. 요청에 명시되지 않은 필드는 기존 STRICT JSON 규칙으로 거부합니다.
- 비밀번호가 있으면 현재 비밀번호를 확인합니다. Google 전용 계정은 먼저 POST /api/v1/auth/google/start에 purpose=email_change, rememberMe=false를 보내고 기존 OIDC 왕복을 완료합니다. status=email_change_verified 결과는 같은 세션·사용자·sessionVersion에 묶이며 5분 이내 한 번만 인증 요청에 사용할 수 있습니다. 기존 탈퇴용 reauthenticated 결과는 사용할 수 없습니다. 재인증 취소·실패는 기존 앱 로그인을 종료하지 않습니다.
- 새 주소는 DTO 검증 전에 strip/lowercase로 정규화하고 요청·최종 저장 모두 LoginInput과 동일한 형식·길이 검증을 적용합니다. 현재 주소와 같으면 400 VALIDATION, 이미 사용 중이면 409 EMAIL_ALREADY_EXISTS입니다. 본인 확인 실패는 401 INVALID_CREDENTIALS, 만료·잘못된 코드/증명은 400 VALIDATION입니다. 로그인 상태가 변경됐으면 401 UNAUTHENTICATED입니다. 이메일 주소 사용 여부는 본인 확인을 마친 사용자에게만 확인됩니다.
- 인증번호 유효기간은 10분, 재전송은 60초 이후, 사용자별 시간당 최대 10회, 잘못된 코드 입력은 최대 5회입니다. IP별 기존 발송/확인 제한도 적용하며 429에 Retry-After를 보냅니다. 번호는 Argon2id 해시, 256비트 증명은 SHA-256 해시로 저장합니다. 가입용 인증과 테이블·목적을 분리하며 재전송/재확인은 이전 증명을 무효화합니다. 확인을 늦게 해도 원래 10분을 넘겨 연장되지 않습니다.
- 최종 변경은 사용자→인증 행 잠금 안에서 기존 주소·새 주소·세션 버전·증명을 다시 검사합니다. DB 고유 제약 충돌도 409로 변환하며 주소 변경·증명 소비·전체 로그인 유지 증명 폐기·알림 저장이 함께 롤백됩니다.
- 성공하면 session_version 증가와 모든 remember 로그인 증명 폐기로 모든 기기의 인증을 무효화합니다. 현재 기기도 로그아웃하며 자동 재로그인하지 않습니다. FE는 204 뒤 로컬 인증 상태를 지우고 로그인 화면으로 이동해야 합니다. 연결이 끊겨 결과가 불확실하면 먼저 기존 세션 상태를 확인하고, 종료됐으면 사용자가 새 주소 또는 기존 Google 연결로 로그인합니다.
- 기존/새 주소 모두 변경 알림을 보냅니다. 변경과 함께 outbox에 저장하고 최대 20건씩 60초 간격으로 처리합니다. 실패는 1분부터 최대 1시간 간격으로 재시도하며 성공 시 즉시 삭제, 7일 초과 실패는 개수만 경고하고 삭제합니다. 전송 후 DB 커밋 실패 시 중복 알림이 가능하므로 알림은 정보 제공용입니다. 본문에 상대 주소나 토큰은 넣지 않습니다. 주소·비밀번호·코드·증명·SMTP 예외 원문을 로그에 남기지 않습니다.
- 인증 행은 마지막 발송 후 1일을 넘기면 삭제합니다. 정리는 SMTP 전송 전 별도 REQUIRES_NEW 트랜잭션으로 커밋하며, 정리에 실패해도 알림 조회·전송·재시도는 계속합니다. 탈퇴 시 두 신규 테이블 모두 FK cascade로 삭제합니다. 테스트용 moneysheet.email-change.notifications.enabled=false는 알림 전송과 만료 정리 작업을 함께 중단합니다. 운영 기본값은 true입니다.

V21__email_change.sql은 두 신규 테이블만 추가하는 선행 호환 migration입니다. **배포 전 별도 승인·백업 → V21 적용/validate → BE 교체 → FE 연동** 순서로 진행합니다. 자동 앱 실행 시 migration하지 않습니다. 이번 작업에서 개발·운영 DB는 변경하지 않았습니다. BE 빌드 산출물 버전 1.0-SNAPSHOT과 앱 1.11.0은 별개입니다.

## 생활 예산 명칭 전환 — #85

`LivingBudgetPaymentMode`, `BudgetDtos.LivingBudget` 및 `livingBudget*` 내부 이름으로 정리했습니다. 기존 계산·정수 금액·최초 시작일·월 독립·고정비 구분은 유지합니다.
예산·요약·분석은 `/api/v2`에서 새 JSON 이름을 제공합니다. `/api/v1`은 `LegacyBudgetContract`가 기존 food 계열 JSON 및 검증 필드 경로를 변환하며 기존 PWA를 지원합니다. 두 이름을 동시에 보낸 설정 요청은 400 VALIDATION입니다. v2는 예전 JSON 필드를 받지 않습니다.

| v1 | v2 |
|---|---|
| food | livingBudget |
| foodSummary | livingBudgetSummary |
| foodStartDate / foodStartDateEditable | livingBudgetStartDate / livingBudgetStartDateEditable |
| foodBudget / remainingFood | livingBudgetAmount / remainingLivingBudget |
| PUT /months/{month}/food-budget | PUT /months/{month}/living-budget |

기존 v1 예산 경로는 유지합니다. 두 버전의 예산 Controller에는 food-budget/living-budget 경로 별칭이 있으며, FE는 v2 living-budget만 사용합니다. 인증·카테고리·결제수단·내역은 v1을 유지합니다. Swagger는 기존 v1에 Legacy 스키마를 분리하고 deprecated로 표시합니다.

### V22 적용·복구 경계

- V1–V21은 수정하지 않습니다. V22는 monthly_budgets의 다섯 food_* 컬럼과 관련 CHECK 이름만 변경하며 값·기본값·NULL·행·PK/FK는 유지합니다. 하나의 MySQL atomic ALTER로 수행합니다.
- 자동 migration은 계속 비활성입니다. 대상 DB 확인·별도 승인·백업·쓰기 중단 후 V22 migrate/validate, 새 BE의 Hibernate validate 및 v1/v2 동작 확인을 마치고 FE를 배포합니다. 구 BE는 변경된 DB 컬럼을 읽지 못하므로 DB 적용과 BE 교체 사이에는 점검 시간이 필요합니다.
- FE만 먼저 배포하지 않습니다. FE 롤백은 이전 번들+새 BE 조합으로 가능합니다. 구 BE로 되돌릴 때는 쓰기를 중단하고 사전 백업의 DB와 해당 BE 이미지를 함께 복구·검증합니다. V22 이후 기록이 있다면 복구 전에 별도 보존·재반영 계획이 필요합니다. schema_history 삭제나 repair로 되돌리지 않습니다.
- 구 PWA 사용·캐시 만료·롤백 검증이 끝날 때까지 v1 호환을 유지합니다. 제거 일정은 별도 이슈로 확정합니다.
- 격리 Testcontainers 테스트는 `LivingBudgetMigrationTest`, `BudgetIntegrationTest`, `SummaryIntegrationTest`에 있습니다. 개발·운영 DB 적용 여부와 자동화 통과 여부는 별개로 기록합니다.

## Google Identity Services — #87

Google 기능이 활성화되면 status에 identityEnabled=true를 추가하고 로그인·신규 가입용 공식 SDK credential 경로를 제공한다. 기존 OIDC callback/연결/탈퇴 재인증 API는 유지한다. 앱 버전 목표는 FE #140과 같은 1.13.0이며 BE 산출물 1.0-SNAPSHOT과 구분한다. 새 의존성·DB migration은 없다.

| 메서드 | 경로 | 계약 |
|---|---|---|
| POST | /api/v1/auth/google/identity/start | CSRF, 비로그인, {rememberMe}; {clientId,attemptId,nonce} |
| POST | /api/v1/auth/google/identity/credential | CSRF, 비로그인, {attemptId,credential}; 204 후 기존 status와 실제 세션 재조회 |
| POST | /api/v1/auth/google/identity/cancel | CSRF, {attemptId}; 해당 시도만 취소, 204 |

시도는 현재 브라우저 세션에만 연결되며 10분 만료·단일 사용이다. 재시작/취소된 시도와 잘못된 nonce를 거부한다. 기존 Spring Security OAuth2의 Nimbus 검증기로 Google JWKS/RS256·issuer·audience·발급/만료와 서버 nonce를 확인하고 기존 email_verified/도메인 정책을 적용한다. Client Secret은 서버에만 유지하며 credential은 로그·URL·DB에 보관하지 않는다. 응답 DTO/서버 임시 증명은 toString을 가린다.

인증 검증 중 취소/새 흐름/다른 로그인 세션 확립을 다시 확인한다. 연결된 sub는 기존 세션·로그인 유지 정책으로 로그인하고, 신규 사용자는 기존 signup_required 또는 link_required로 이어진다. 동일 이메일 자동 연결은 하지 않는다. 관리자 connector는 거부한다. 개발/운영 OAuth 클라이언트에 각각 실제 origin을 승인된 JavaScript 원본으로 등록해야 한다. Google 공식 계정 선택 위치는 FE가 보장하지 않는다.

PR #88 리뷰 보완. /api/v1/me/authentication-methods는 Google 이메일과 같은 사용자 행에서 얻은 userId 문자열을 함께 반환한다. FE 프로필과 다른 ID이거나 구버전 응답에 ID가 없으면 브라우저 계정 목록에 결합 저장하지 않는다. DB 변경은 없다.

## PR #88 세션·가입 신원 보완 — 2026-12-17

비밀번호 로그인·로그인 유지 복원·Google 인증의 최종 세션 기록은 같은 HttpSession 잠금을 사용한다. 이미 저장된 다른 사용자의 인증은 CONFLICT로 보존한다. GIS 검증 중 다른 로그인이 완료되어도 GIS는 그 인증을 덮어쓰지 않는다.

GET /api/v1/auth/google/status는 signup_required에서 resultId(UUID)를 제공한다. FE는 화면에 표시한 결과의 resultId를 POST /api/v1/auth/google/signup에 필수로 제출한다. 누락은400 VALIDATION, 다른 탭에서 결과가 교체된 경우409 CONFLICT이며 계정을 생성하지 않는다. 이미 인증된 세션의 가입 제출도 거부한다. 같은 결과의 검증 실패 후 재시도는 유지한다. FE 폼은 resultId가 바뀌면 초기화한다.

인증 시도는 OIDC/GIS 방식을 구분한다. OIDC 인가 요청·callback은 OIDC 시도만, GIS credential은 GIS 시도만 처리한다. GIS 시도 중 지연된 OIDC 시작은400으로 거부하고 현재 GIS 시도와 기존 세션을 보존한다. 새 시도 시작·취소·state/PKCE 검증은 유지한다.

이미 병합된 FE #150의 후속 보완을 먼저 배포하고 BE #88을 반영해야 신규 Google 가입의 resultId 계약이 맞는다. 새 FE는 이전 BE의 필드 생략을 허용하지만 새 BE는 이전 FE의 ID 없는 가입을 안전하게 거부한다. 버전은1.13.0 유지, DB migration·새 의존성 없음.
