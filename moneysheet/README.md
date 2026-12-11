# MoneySheet Backend App

## UR07 카테고리 관리 (#39)

- 카테고리 `PATCH /api/v1/categories/{id}`는 name만 받고200 Category를 반환합니다. 같은 사용자/영역/방향의 다른 항목과 중복이면409 CONFLICT와 name 필드 오류이며 자동 병합하지 않습니다.
- `DELETE /api/v1/categories/{id}`는204·본문 없음, 미존재/타인/재삭제는404입니다. 참조 예산·거래·지급은 삭제하지 않고 카테고리 참조만 미분류로 바꿉니다.
- 고정비 categoryId는 null/생략으로 생성·수정·완료할 수 있고 조회/전달 복사도 null을 보존합니다. 내역의 미분류도 유지합니다.
- **V5__category_management.sql**은 고정비 category_id nullable와 두 카테고리 FK SET NULL을 적용합니다. 기존 V1~V4는 수정하지 않습니다. 같은 ALTER에서 FK 이름 충돌을 피하도록 교체 제약 이름을 구분합니다.
- 일반 bootRun은 migration을 실행하지 않습니다. 실제 개발 DB에는 자동 적용하지 않았습니다. 기존 FE는 nullable 응답을 처리하지 못할 수 있으므로 FE #41과 함께 준비하고 대상 DB 확인·백업·명시 승인 후 dbInfo→dbMigrate→dbValidate를 수행합니다.
- local Swagger의 categories 그룹에 조회/생성/수정/삭제와 세션/CSRF를 표시합니다. 동시 쓰기는 기존 사용자 행 잠금을 공유하며 과거 예산 금액 편집 제한과 공통 카테고리 이름/참조 변경은 구분합니다.
- Windows: `gradlew.bat test compileIntegrationTestJava bootJar --no-daemon --console=plain`. Docker 환경: `bash ./gradlew check bootJar --no-daemon --console=plain`. 통합 테스트는 임시 MySQL이며 기존 개발 DB를 사용하지 않습니다.

아래 개별 이슈의 ‘미구현·적용 전’ 문구와 테스트 개수는 당시 이력이며 UR07 현재 구조와 구분합니다.

## Category API (Issue #14, WBS 3.1)

`GET /api/v1/categories` returns the authenticated user's categories as `{ "items": [...] }`.
Optional `scope` and `direction` filters are supported. `POST /api/v1/categories` creates or
reuses a category with the same normalized name for that user, scope, and direction. Both new
and reused results return HTTP 200. `fixedBudget` requires `direction: null`; `mainTransaction`
requires `income` or `expense`. Both endpoints require a session, POST requires CSRF, and
responses use `Cache-Control: no-store`.

Verification on 2026-11-13 (Windows): `gradlew.bat test compileIntegrationTestJava bootJar
--no-daemon --console=plain` passed. The Testcontainers MySQL `integrationTest` task was
attempted but could not start because no Docker host is available on this machine; therefore
the concurrency and database-isolation tests are compiled but not yet runtime-verified here.
Run `gradlew.bat check bootJar --no-daemon --console=plain` on a Docker-enabled host before
merge. The GET/POST payload and status were checked against the approved OpenAPI category
schemas; generated `/v3/api-docs` was not runtime-checked without a database.

이 디렉터리는 MoneySheet 백엔드 실제 애플리케이션 루트입니다.

## Convention Summary

- 공식 문서: [../../docs/planning/project-convention.md](../../docs/planning/project-convention.md)
- Branch: `feature/<Issue_Number>-<Domain>`
- Commit: `[<Prefix>] #<Issue_Number> <Description>`
- Pull Request: `[<Prefix>] #<Issue_Number> <Description>`

## Before You Start

1. issue를 생성하고 milestone, label, project를 설정합니다.
2. feature branch를 생성합니다.
3. 작업 후 commit / push / PR을 진행합니다.
4. `develop` branch로 squash merge 합니다.


## 로컬 MySQL 연결 — 이슈 #3

- Java 21, Gradle Wrapper 사용. MySQL Connector/J 버전은 Spring Boot BOM으로 관리합니다.
- Windows에서 BE를 실행하고 Ubuntu의 MySQL에는 SSH 터널로 연결합니다.
- 먼저 Tailscale 로그인 후 별도 터미널에서 아래 터널을 유지합니다.

```powershell
ssh -N -o ExitOnForwardFailure=yes -L 127.0.0.1:13306:127.0.0.1:3306 ubuntu-tailscale
```

IntelliJ 내부 SSH 터널은 BE 프로세스와 공유되지 않습니다. 13306이 이미 사용 중이면 기존 터널의 대상부터 확인하세요.

IntelliJ 실행 설정의 환경변수에 다음을 설정합니다.

```text
SPRING_PROFILES_ACTIVE=local
DB_USERNAME=moneysheet_app
DB_PASSWORD=<Ubuntu .env의 APP_PASSWORD 값>
```

기본 DB URL은 `jdbc:mysql://127.0.0.1:13306/moneysheet_dev?sslMode=REQUIRED`입니다.
다른 터널 포트를 사용하면 `DB_URL`로 변경합니다. `sslMode=REQUIRED`는 DB TLS 암호화를 요구하며,
서버 신원 확인은 기존 호스트 키를 검증하는 SSH 터널로 보장합니다. DB URL을 외부 DB 직접 접속용으로 사용하지 않습니다.
root나 마이그레이션 계정을 애플리케이션 실행에 사용하지 않습니다.

`.env.example`은 입력 항목 안내이며 Spring Boot가 `.env`를 자동으로 읽지는 않습니다.
실제 비밀번호를 README·커밋·명령 인자에 넣지 마세요. 기존 `application-secret.yml`은 자동 포함하지 않습니다.

```powershell
.\gradlew.bat clean compileJava bootJar -x test --no-daemon --console=plain
# 위 환경변수를 실행 프로세스에 설정한 뒤
.\gradlew.bat bootRun --args='--spring.profiles.active=local'
```

local 프로필의 HTTP 서버는 `127.0.0.1:8080`에만 바인딩합니다.
`ddl-auto: validate`로 기존 스키마와 엔티티를 대조하며 테이블을 자동 생성·변경하지 않습니다.
Flyway 및 업무 테이블 생성은 후속 작업이며 현재 업무 API가 없어 `/`는 404를 반환할 수 있습니다.


## Flyway 전용 실행 — 이슈 #6 / 1차 체크포인트

일반 `bootRun`과 `bootJar`에는 Flyway 실행기를 포함하지 않습니다.
`src/migration/java`는 별도 소스 영역이며 Boot BOM으로 의존성 버전을 관리합니다.
전용 실행기는 Spring 컨텍스트·웹 서버·JPA를 시작하지 않고 명령 처리 후 종료합니다.

SSH 터널을 유지하고 실행 프로세스에 아래 환경변수를 지정하세요.
`.env`는 자동으로 읽지 않으며 비밀번호는 명령 인자에 넣지 않습니다.

```text
MIGRATION_DB_URL=jdbc:mysql://127.0.0.1:13306/moneysheet_dev?sslMode=REQUIRED
MIGRATION_DB_USERNAME=moneysheet_migration
MIGRATION_DB_PASSWORD=<서버 MIGRATION_PASSWORD 값>
```

```powershell
.\gradlew.bat dbInfo --no-daemon --console=plain
.\gradlew.bat dbValidate --no-daemon --console=plain
# 대상 DB 상태 확인·백업 후 명시적으로 실행하는 변경 명령
.\gradlew.bat dbMigrate --no-daemon --console=plain
```

일반 앱은 기존 DB_* 환경변수만 사용합니다. 마이그레이션은 MIGRATION_DB_* 세 값을 필수로 요구하며 앱 계정으로 대체하지 않습니다.
태스크의 안전 설정은 Java 실행기에 직접 적용합니다. `spring.flyway.*` 설정에 의존하지 않습니다.
clean 금지·스키마 자동 생성 금지·자동 baseline 금지·적용 전 검증 및 파일명 검증을 사용합니다.
clean/baseline/repair 명령은 제공하지 않습니다.

최초 SQL은 `src/migration/resources/db/migration/V1__init_schema.sql`에 있습니다.
신규 SQL이 PENDING인 상태에서 단독 dbValidate는 실패할 수 있습니다. dbInfo로 상태를 확인한 후,
승인·백업이 완료된 대상에 dbMigrate를 실행하고 dbInfo/dbValidate로 적용 결과를 확인합니다.
migrate 자체의 적용 전 검증은 활성화되어 있습니다. SQL 없는 migrate는 거부합니다.
마이그레이션 파일은 앱 JAR에 포함하지 않고 Gradle 작업 소스와 함께 관리합니다. 운영 실행 패키징은 배포 단계에서 정합니다.

적용 전 대상 DB·기존 테이블/데이터·Flyway 이력을 재확인하고 백업합니다.
비어 있지 않은 DB에 이력이 없으면 자동 baseline으로 우회하지 않습니다.
MySQL DDL 실패는 일부 변경을 남길 수 있으므로 실패 시 재실행·repair·테이블 삭제를 자동 수행하지 않습니다.
서버 실제 .env는 Git에 포함하지 않으며 로그 공유 전 비밀값을 확인합니다.


### 2차 체크포인트 적용 기록 — 2026-11-11

- 대상: Ubuntu 개발 DB `moneysheet_dev`. 적용 직전 업무 테이블·Flyway 이력이 없는 빈 스키마임을 확인.
- 적용 전 백업: `/home/danielhw99/moneysheet-db-dev/recovery/20261111T081151Z-before-flyway-v1/moneysheet_dev-before-v1.sql` (권한 600, SHA-256 기록). 백업 복원 실습은 이번 작업에서 미수행.
- 최초 SQL은 승인된 ERDCloud DDL과 CREATE TABLE 본문이 동일. 업무 테이블 8개·제약·인덱스·고정여유비 생성 컬럼 반영.
- 마이그레이션 계정으로 V1 적용 성공. 재실행은 up to date, info는 SUCCESS, validate는 1개 성공.
- DB 확인: 업무 테이블 8개 + flyway_schema_history, V1 성공 이력 1개, 설치 계정 moneysheet_migration.
- 트랜잭션 내 수동 검증 20항목: 일반 고정비 복수/생성 컬럼 NULL, 고정여유비 월 연결/중복 거부/미존재 허용, 금액 0/상한/초과, 월 중복/월초 날짜, 식비 0/READY 미입력/DRAFT 미입력, 메모 미완료/당일 완료/이전 날짜/다른 월/초 단위, FK 누락/참조 중 삭제, 이메일 중복.
- 검증 입력은 전부 롤백, 업무 테이블 행 수 모두 0. 롤백해도 AUTO_INCREMENT 번호에 빈 구간이 생길 수 있으며 연속성을 요구하지 않음.
- Gradle 기본 리소스 경로를 중복 등록한 문제는 제거. 단독 validate의 PENDING 거부는 검증 완화 없이 실행 순서를 바로잡음.
- JPA 엔티티·업무 API는 아직 미구현. ddl-auto는 none 유지. 적용된 V1 파일을 수정하지 않고 후속 스키마 변경은 V2 이상으로 추가.
- 자동화 테스트 코드는 추가·실행하지 않음. 위 기록은 실제 수동 DB/명령 검증 결과.


## JPA 매핑 — 이슈 #8 / 1차 체크포인트

- user/category/budget/transaction/memo/payment/cashflow 도메인별 entity 패키지에 업무 엔티티 8개 구성.
- BaseEntity: IDENTITY Long ID, created_at/updated_at DATETIME(6). JPA 생명주기 콜백에서 UTC·마이크로초 정밀도로 시각 관리. 직접 SQL·bulk UPDATE에는 콜백이 적용되지 않음.
- 금액/식비는 Long, 날짜는 LocalDate, 사용 시각은 LocalTime, UTC 저장용 시각은 LocalDateTime. LocalDateTime 필드명은 합의한 Date 접미사 사용.
- ENUM은 EnumType.STRING 및 VARCHAR JDBC 타입으로 매핑하여 기존 MySQL VARCHAR 스키마 유지.
- 부모 관계는 단방향 ManyToOne LAZY. Cascade·orphanRemoval·양방향 컬렉션은 추가하지 않음. 엔티티를 API 응답으로 직접 노출하지 않음.
- allowance_month_id는 DB 생성 컬럼이므로 매핑하지 않음. 월 관계는 monthlyBudget으로 확인.
- Repository·업무 Service·API·업무 입력 검증 및 수정 메서드는 후속 작업. public 무인자 생성자·전체 setter·엔티티 toString은 제공하지 않음.
- 1차에서는 기본 ddl-auto none 유지. 영구 validate 설정 전환과 실제 저장·조회는 2차 체크포인트.


### 1차 검증 기록 — 2026-11-11

- Java 21 clean compileJava bootJar 성공. 자동화 테스트 코드 추가·실행 없음.
- 업무 엔티티 8개의 매핑 컬럼을 V1과 정적 대조. 의도적으로 제외한 allowance_month_id 외 누락 없음.
- 검증용 실행에서만 ddl-auto=validate를 지정하여 실제 MySQL V1 스키마와 대조·기동 성공. 일반 설정은 none 유지.
- 검증용 localhost:13316 SSH 터널과 HTTP 18080 사용 후 종료. 기존 사용자 터널·실행 프로세스는 종료하지 않음.
- 검증 전후 DB 테이블 목록 동일. 이번 단계는 저장/수정·Repository·감사 시각 콜백의 실제 동작 확인을 포함하지 않음(2차 범위).


## JPA 저장 계층 — 이슈 #8 / 2차 체크포인트

- 도메인별 JpaRepository 8개 추가. 현재는 기본 저장·조회 인터페이스만 제공하며 Controller로 노출하지 않음.
- 사용자별 데이터 접근·소유권·기간·금액 등 업무 검증은 후속 Service/API에서 구현. Repository 존재 자체로 접근 통제를 보장하지 않음.
- 기본 ddl-auto는 validate. 최초 DB에서는 별도 dbMigrate로 스키마를 먼저 적용하고 앱을 기동. 앱 실행 시 테이블 자동 생성·수정·Flyway 적용 없음.
- 1차 기록의 none 설정은 당시 상태. 2차부터 validate를 기본으로 유지.
- 수정용 업무 메서드·API는 이번 범위에 추가하지 않음. 시각 콜백은 JPA 변경 감지에 적용되며 직접 SQL·bulk UPDATE에는 적용되지 않음.


### 2차 검증 기록 — 2026-11-11

- Java 21 clean compileJava bootJar 성공. 기본 validate 설정으로 실제 앱 JAR 기동 성공, Spring Data Repository 8개 등록 확인.
- 저장소 외부 임시 실행기에서 실제 Repository 8개로 저장·flush 후 EntityManager.clear하여 재조회. JUnit·테스트 소스·프로덕션 검증용 API는 추가하지 않음.
- 식비 READY/DRAFT 및 NULL, 입출금·메모·고정비·월 수익 종류, 미분류 카테고리·선택 카테고리, 9,999,999,999원 Long, 한글 문자열, DATE/TIME/DATETIME(6) 왕복 확인.
- 단방향 부모 지연 로딩과 실제 관계 조회 확인. 고정여유비 생성 컬럼은 직접 입력하지 않고 DB 계산값·일반 고정비 NULL 확인.
- 수동 실행기에서 Hibernate 프록시를 해제한 실제 엔티티 필드를 반사 방식으로 변경하여 dirty checking 확인. 제품 엔티티의 수정 API는 후속 업무 구현 범위로 유지.
- 생성/수정 시각의 최초 동일 값·UTC·마이크로초 정밀도, 수정 시 created_at 유지·updated_at 증가 확인.
- 자식 거래 삭제 후 부모 월 예산·사용자 보존 확인. 모든 검증 쓰기는 하나의 트랜잭션에서 롤백.
- 검증 전후 업무 행 수 모두 0, 스키마 지문·Flyway 이력 동일. AUTO_INCREMENT 번호는 롤백 후에도 증가할 수 있어 스키마 지문에서 카운터 값만 제외.
- 검증 코드는 앱 JAR에 포함되지 않음. 일반 앱 JAR에도 Flyway 실행기/라이브러리가 없고, V1 SQL·DB 스키마 변경 없음.
- 검증용 BE·SSH 터널 종료. 기존 사용자 실행 프로세스와 터널은 유지.


## API 공통 처리 — 이슈 #10 / 1차 체크포인트

- 성공 DTO 직접 반환·204 본문 없음 유지. ApiResponse 래퍼·ResponseBodyAdvice는 추가하지 않음.
- common.error: ApiError(code/message/fieldErrors/traceId), ApiFieldError, 계약 ErrorCode, ApiException, GlobalExceptionHandler.
- Spring MVC 입력/본문/경로/메서드 오류와 업무 ApiException을 공통 JSON으로 변환. HTTP 상태·Allow/Accept 등 원래 헤더 유지. fieldErrors는 해당 없으면 빈 배열.
- 필드 오류에 rejectedValue나 예외 원문을 넣지 않음. 1차 필드 메시지는 안전한 공통 문구이며 상세 검증 규칙은 2차에 연결.
- 예기치 않은 예외는 INTERNAL_ERROR로 응답. 서버 오류 로그에도 추적 ID·예외 클래스만 기록하며 예외 메시지·SQL·스택을 직접 출력하지 않음.
- common.web.TraceIdFilter: 서버 UUID 생성, 응답 X-Trace-Id와 오류 본문 traceId 일치. 외부 헤더를 신뢰하지 않으며 요청 종료 후 MDC 복원/정리.
- ApiException의 RATE_LIMITED는 양수 재시도 초를 필수로 받아 Retry-After 헤더 반환. 실제 인증·CSRF·요청 제한 필터 구현은 후속 범위.
- 인증 필터/서블릿 컨테이너에서 MVC 밖으로 발생한 오류는 Advice 범위 밖. 인증 필터 연결은 인증 이슈에서 구현.
- 업무 Controller·검증용 endpoint·Swagger·전역 데이터 변환은 이번 1차 범위에서 추가하지 않음. 수동 HTTP 검증용 코드는 저장소 밖에서만 실행.


### API 1차 검증 기록 — 2026-11-11

- Java 21 clean compileJava bootJar 성공. 제품 테스트 코드·업무 Controller 추가 없음.
- 저장소 외부 임시 Controller로 실제 HTTP 확인: 정상 DTO 직접 반환, 204 빈 본문, 잘못된 JSON/필드 검증/타입/필수값(400), 미존재 경로(404), 메서드(405·Allow 유지), 미지원 미디어(415), 업무 충돌(409), 요청 제한 형식(429·Retry-After), 예상하지 못한 오류(500).
- 오류 10종의 code/message/fieldErrors/traceId 형식·JSON·no-store 확인. fieldErrors는 해당 없으면 빈 배열. 입력값·기본 바인딩 메시지·예외 원문 미노출.
- 응답 헤더 X-Trace-Id는 하나이며 오류 본문과 동일. 정상 요청에서 MDC 값과 일치, 요청별 UUID 상이, 외부 X-Trace-Id 무시 확인.
- 실행 환경 DEBUG 설정으로 Spring의 예외 원문 DEBUG 로그가 나오는 것을 발견해 org.springframework.web=INFO 및 Hibernate SQL/bind/extract 로그 OFF를 명시. 재검증에서 예외 원문 미출력 확인. 운영에서 로깅 수준을 다시 높이거나 별도 로거를 추가하면 비밀값 노출을 재점검해야 함.
- 임시 Controller는 앱 JAR에 미포함. DB 테이블·Flyway 이력 동일. 검증용 BE와 SSH 터널 종료.
- Bean Validation 의존성/상세 규칙, ID·날짜 등 변환, Swagger UI는 2차 범위. 인증·CSRF·실제 요청 제한 기능은 미구현.


## API 입력·출력·Swagger — 이슈 #10 / 2차 체크포인트

- Boot 4.1.2의 Jackson 3 API 사용. springdoc-openapi 3.2.0을 명시 고정, Bean Validation은 Boot BOM 관리.
- DTO ID는 ApiId를 사용해 JSON 숫자 문자열로 직렬화. JSON 숫자 ID·0·음수·선행 0·Long 범위 초과 거부. 필수 ID는 DTO 필드에 @NotNull 추가, 선택 ID는 null 허용. 모든 Long을 문자열로 바꾸지 않음.
- 입력 금액 Long에는 @MoneyAmount 적용: 필수·1~9,999,999,999원. JSON 문자열 금액·소수→정수 강제 변환 거부. 부호 있는 합계에는 MoneyAmount를 적용하지 않음.
- JSON·query/path의 LocalDate yyyy-MM-dd, LocalTime HH:mm, YearMonth yyyy-MM 형식을 엄격하게 처리. 잘못된 날짜·초 단위 시간·형식 축약 거부. LocalDateTime 메타데이터 형식은 이번 범위에서 변경하지 않음.
- API ENUM은 DB ENUM과 별도 DTO enum으로 구현하고 ApiEnum.getValue에 계약 값을 명시. JSON 역직렬화용 @JsonCreator 팩토리에서 ApiEnum.fromValue를 호출. MVC query/path는 직접 선언한 ApiEnum 구현 enum 매개변수에 엄격한 바인딩 적용. 선택 필터는 @RequestParam(required=false) enum으로 선언하고 Optional/컬렉션 래퍼 바인딩은 이번 공통 도구 범위에 포함하지 않음. DB enum/ErrorCode를 전역 소문자로 변경하지 않음.
- 이름·제목·닉네임은 DTO에서 ApiText.normalize를 명시 호출하고 @NotBlank/@Size 등 제약을 선언. 전역 String trim은 없으며 비밀번호에는 normalize를 사용하지 않음.
- 승인 계약의 additionalProperties=false에 맞춰 알 수 없는 JSON 필드 거부. nullable 필드의 필수 키 존재 여부는 각 업무 DTO의 @JsonProperty(required=true) 등으로 후속 구현 시 명시.
- local 프로필에서만 Swagger UI /swagger-ui/index.html, /v3/api-docs 활성화. 기본/운영 프로필은 비활성. 문서 API 경로는 업무 API prefix와 별개.
- 현재 실제 업무 Controller가 없으므로 문서 paths가 비어 있는 것이 정상. 승인된 openapi.json의 미구현 endpoint를 생성 문서로 복사하지 않음. 생성 OpenAPI 3.0 문서와 설계 계약의 endpoint/필드/제약을 기능 구현 시 대조.
- 세션·CSRF 요청 지원과 사용자별 소유권·월 상태·금액 합계 검증은 인증/업무 API 구현 단계. API 기반 도구 존재만으로 업무 검증 완료를 뜻하지 않음.


### API 2차 검증 기록 — 2026-11-12

- Java 21 클린 컴파일/bootJar 및 실제 기동 확인. 실제 업무 API·자동화 테스트 소스는 추가하지 않음.
- 저장소 외부 임시 DTO/Controller로 실제 HTTP 확인. 정상 ID/금액/날짜/시간/월/ENUM 왕복, 제목 앞뒤 공백 제거, 비밀번호 공백 유지, 부호 있는 안전 정수 합계의 숫자 반환 확인.
- JSON 입력 거부 32항목: 숫자/0/음수/선행 0/범위 초과/NULL/공백 ID, 금액 0/음수/상한 초과/소수/실수/문자열/불리언/NULL, 잘못된 날짜·윤년·축약·타임스탬프, 24시·초 단위·축약·숫자 시간, 잘못된 월, 대문자/미정 ENUM, 공백/숫자 제목, 미정 필드, 필수 ID/금액 누락. 공통 VALIDATION 400 형식 확인.
- 금액 1원/9,999,999,999원 허용. query/path의 정상 형식과 잘못된 ID/날짜/시간/월/ENUM 5종 거부 확인.
- Spring 바인딩의 enum 이름 fallback을 확인하여 ApiEnumBinding의 전용 편집기로 API enum 이름 우회 입력을 차단. DB enum·오류 코드는 전역 변환하지 않음.
- 기존 500 오류 코드 대문자·예외 원문 미노출 및 204 빈 본문 유지 확인.
- Swagger 생성 문서: ID 문자열·정수 금액 상하한·camelCase enum·날짜/시간/월 패턴·오류 필수 필드·additionalProperties=false 확인. 미지정 자유형 Map 스키마는 DTO 제한 대상으로 바꾸지 않음.
- 실제 제품 앱의 local 프로필에서 UI·OpenAPI 200 및 업무 paths 빈 상태 확인. 비local 프로필에서 /v3/api-docs(.yaml 포함)·swagger-config·/swagger-ui/index.html·/swagger-ui.html 모두 404 확인.
- 승인된 계약 v0.1.1의 경계 규칙과 대조. 전체 42개 업무 API의 HTTP 구현/정합성 검증 완료를 뜻하지 않음.
- DB 테이블·Flyway 이력 변경 없음. 검증용 앱·터널 종료. UI를 직접 보려면 IDE Gradle 새로고침 후 local 앱 재실행, 기존 SSH 터널 유지.

## 인증 구현 및 테스트 — 2026-11-13

- API: GET `/api/v1/auth/csrf`, POST `/api/v1/auth/signup`, POST `/api/v1/auth/login`, POST `/api/v1/auth/logout`, GET `/api/v1/me`.
- 가입 성공은 201 Profile을 반환하며 기존 비밀번호 로그인 경로로 자동 로그인합니다. 세션 ID 교체·기존 CSRF 폐기 후 CSRF를 다시 취득합니다. 새 로그인 유지 증명은 발급하지 않습니다. 개인정보처리방침 현재 버전 `2026-12-01`, `moneysheet.auth.privacy-policy-version`으로 설정하며 서버 값과 다르면 거부.
- 이메일 앞뒤 공백 제거·Locale.ROOT 소문자, 닉네임 앞뒤 공백 제거. 비밀번호는 변환하지 않음.
- 신규 비밀번호 10~20 Unicode 코드포인트, 초기 로컬 흔한 비밀번호 차단 목록. Argon2id 19456 KiB/2회/병렬1, salt16/hash32, `{argon2id}` 식별자 저장. BouncyCastle 1.86은 Boot BOM 관리 대상이 아니므로 명시 고정.
- 제한된 초기 차단 목록은 전체 유출 비밀번호 사전을 대체하지 않음. 공개 운영 전 목록 확장 여부를 별도 검토.
- 로그인은 가입 최소 길이를 소급 적용하지 않으며 128 코드포인트 상한 적용. 미등록 계정도 더미 해시 비교. 비밀번호·쿠키·CSRF 토큰 로그 금지.
- CSRF 취득 → 가입 또는 로그인 POST에 응답의 headerName/token 전송. 로그인 성공 후 세션 ID가 교체되고 기존 CSRF 토큰은 폐기되므로 다시 취득.
- GET me는 인증 사용자 ID로 DB 조회. POST logout은 유효한 CSRF로 현재 세션·쿠키를 폐기하고 본문 없는 204 반환.
- 서버 메모리 세션은 유휴30분/최대12시간이며 로그인 유지 증명으로 복원할 수 있습니다. 이메일 가입 성공 시 일반 비밀번호 세션을 만들고, 새 로그인 유지 증명은 별도 로그인 선택에서만 발급합니다. 여러 기기 로그인 허용, 비밀번호 해시는 세션에 보관하지 않습니다.
- 운영 쿠키 Secure/HttpOnly/SameSite=Lax/Path=/, Domain 미설정. local HTTP에서만 Secure=false. Servlet 세션 추적은 cookie로 제한.
- 프록시 헤더는 기본 신뢰하지 않음. 요청 제한은 직접 접속 remoteAddr 기준. Caddy 배포 전 신뢰 프록시/IP 처리 구성 및 위조 헤더 검증 필수. 현재 설정을 그대로 프록시 뒤에 두면 사용자들이 같은 IP 제한을 공유할 수 있음.
- 로그인 IP 1분30회, 가입 IP 1시간10회. CSRF를 통과한 인증 POST를 계산. 계정15분 내5회 실패하면 이후15분 제한. 429/Retry-After 반환. 성공 시 계정 실패 초기화.
- 카운터는 가입 IP·로그인 IP·계정별 독립 저장소에 각각 최대10,000키, TTL 경과 시 정리. 가득 차면 임의 제한 기록을 지우지 않고 신규 키 요청을 429로 거부. 재시작 시 초기화.

### 테스트 실행

Windows Java21 (Docker 불필요):
```powershell
.\gradlew.bat test
```

Ubuntu 또는 GitHub-hosted Ubuntu runner (Docker 필요):
```bash
bash ./gradlew integrationTest --no-daemon
bash ./gradlew check bootJar --no-daemon
```

- test는 단위·MVC, integrationTest는 Testcontainers의 MySQL8.4.13을 생성하여 V1을 명시 적용하고 JPA validate 후 실제 가입·동시 가입·인증 흐름 검증.
- 테스트 DB는 임시 `moneysheet_test`이며 개발 DB/비밀값/SSH 터널을 사용하지 않음. 테스트 DB 초기화만 DDL 허용, 일반 앱 Flyway 비활성화 및 migration 전용 실행은 유지.
- Docker 미준비는 실패하며 자동으로 생략하지 않음. Testcontainers Ryuk으로 임시 자원 정리. 일반 앱 JAR에는 테스트/Flyway 실행 의존성이 들어가지 않음.
- GitHub Actions `BE tests and build`가 PR의 전체 테스트·빌드를 실행하고 보고서를7일 보관. branch 보호 필수 검사 설정은 별도 확인 필요.
- 1차 가입/보안 기반8개, 2차 세션 인증까지15개 빠른 테스트 통과. 최종 실행 수·결과는 PR 기록 참조.
- 이메일 인증·분실 복구·계정 변경·탈퇴·FE 연동은 이번 범위 제외. local Swagger에서 구현된 API만 표시, 실제 세션 쿠키와 CSRF 헤더를 사용. 토큰을 문서 예시에 저장하지 않음.

### 최종 검증 기록 — #12

- Windows Java21: `test compileIntegrationTestJava bootJar` 성공, 빠른 테스트23개 통과.
- Ubuntu 격리 환경: `check bootJar` 성공, 빠른 테스트23개 + MySQL 통합 테스트4개 통과.
- 빈 임시 DB Flyway V1→JPA validate, 중복·동시 가입, 실제 DB 로그인, 계정 실패 제한, 실제 HTTP 세션 쿠키 교체·로그아웃 확인.
- 임시 MySQL은 127.0.0.1 임의 포트만 사용. 테스트 컨테이너 정리 및 기존 개발 DB healthy 유지 확인. 개발 DB에 테스트 데이터를 쓰지 않음.
- Argon2id 단일 encode 측정679ms(초기화 비용이 포함될 수 있는 참고 샘플). 부하·동시 로그인 성능 보장은 아니며 운영 자원 점검은 별도.
- bootJar에서 Flyway·JUnit·Mockito·Testcontainers 및 검증용 클래스 제외 확인. 불필요한 Boot 기본 사용자 자동 생성도 차단.
- STRICT boolean 문자열/숫자 자동 변환 거부, 요청 제한 저장소 상한·시간 경과 해제, Swagger 세션+CSRF AND 조건 회귀 검증.
- CI 결과는 PR 체크에서 확인. 개발용 HTTP 쿠키 설정으로 실제 요청 검증했으며 운영 HTTPS·프록시·FE 연동은 배포/연동 단계에서 별도 확인.

### CodeRabbit 리뷰 보완 — #12 / PR #13

- 가입 IP·로그인 IP·계정 키 저장 용량을 독립시켜 한 유형의 저장소 포화가 다른 유형의 IP 제한 용량을 소모하지 않도록 분리.
- Spring Security PathPatternRequestMatcher로 POST 로그인/가입을 판별하여 인코딩된 경로에도 같은 제한 버킷 적용.
- 세션 getAttribute/setAttribute/invalidate의 동시 무효화 예외 시 현재 요청의 인증 컨텍스트를 지우고 체인을 한 번 계속 실행.
- 로그인은 계정의 실패 수+진행 중 예약 수가5 미만일 때 원자적으로 예약한 뒤 해시 검증. 해시 계산 자체는 전역 잠금 밖에서 수행.
- 성공은 실패 수를 초기화하되 다른 진행 중 예약을 유지. 잘못된 자격 증명은 실패로 집계하며, 저장소/해시 검증 예외는 예약만 해제. close는 중복 호출해도 한 번만 반영.
- 실패5회 확정 시 기존15분 제한 유지. 진행 중 예약으로만 슬롯이 찬 경우 Retry-After1초. TTL이 지나도 진행 중 예약을 제거하지 않음.
- Windows 빠른 테스트35개 통과. 동시10요청 중5개만 해시 진입, 각 키 용량 격리·만료, 인코딩 경로·컨텍스트 경로, 세션 동시 무효화, 예약 예외 정리 회귀 검증 포함.

- 리뷰 수정 후 Ubuntu `check bootJar`: 빠른 테스트35개 + MySQL 통합 테스트4개 통과. 실제 HTTP 쿠키·동시 가입·계정 제한 회귀 확인.


## Main 거래 및 도메인 Swagger — #16

- 거래: `POST/GET /api/v1/months/{month}/transactions`, `GET/PUT/DELETE .../transactions/{id}`.
- 소유한 READY 월에서만 기록하며 과거 READY 월도 수정·삭제 가능합니다. 금액1~9,999,999,999, 날짜와 관리 월 일치, 분 단위 시간, 제목255 코드포인트 이내를 검증합니다.
- categoryId는 필수 JSON 키이며 미분류는 null입니다. 카테고리는 본인 소유 mainTransaction과 입출금 방향이 일치해야 합니다.
- 목록의 date/direction은 선택 필터입니다. limit 기본50/최대100, 날짜·시간·ID 내림차순 키셋 커서입니다. expenseTotal/incomeTotal/total은 현재 페이지가 아닌 필터 전체 합계이며 입금-지출 부호를 사용합니다.
- HMAC 서명 커서는 사용자·월·날짜·방향에 묶입니다. 프로세스별 임의 키이므로 서버 재시작 후 기존 커서는400이며 첫 페이지부터 다시 조회합니다. 기록 변경 중 페이지 snapshot은 보장하지 않습니다.
- MySQL SUM은 BigDecimal로 받고 JS 안전 정수 범위를 넘으면 AMOUNT_RANGE_EXCEEDED입니다. JPA 자동 스키마 변경·Flyway V1 수정은 없습니다.
- Main 일반 입금은 Monthly 수익을 자동 생성하지 않습니다. FE 기록 연동 및 메모/지급/Monthly/요약은 후속 작업입니다.

local Swagger UI:
- 인증: `/swagger-ui/index.html?urls.primaryName=auth`
- 카테고리: `/swagger-ui/index.html?urls.primaryName=categories`
- 예산: `/swagger-ui/index.html?urls.primaryName=budgets`
- 내역: `/swagger-ui/index.html?urls.primaryName=transactions`
- UI 상단 문서 선택으로도 전환합니다. 독립 명세는 `/v3/api-docs/{group}`, 전체 명세 `/v3/api-docs`도 유지합니다.
- 그룹에도 공통 오류 스키마·응답, 세션/CSRF·STRICT 표현·닫힌 DTO 스키마를 적용합니다. 서버 주입 CsrfToken은 사용자 입력에서 숨겼습니다.
- 인증 그룹에서 CSRF 취득 → Authorize → 로그인 → CSRF 재취득 후 업무 그룹으로 이동합니다. 브라우저가 세션 쿠키를 유지하며 필요한 CSRF 입력은 최신 토큰을 사용합니다.
- Swagger는 local에서만 노출합니다. 상기 주소는 BE 호스트/포트 뒤에 붙입니다. 실제 브라우저에서 도메인 전환·직접 URL·CSRF Try it out을 검증했습니다.
- 테스트 실제 결과와 CI 상태는 해당 PR에 기록합니다. 통합 테스트는 임시 MySQL을 사용하며 개발 DB 비밀값에 의존하지 않습니다.

## V2 — 고정여유비를 일반 고정비로 통합

- 이 절은 앞선 V1/JPA 검증 기록보다 우선하는 현재 정책입니다.
- `fixed_budget_items.kind`, `allowance_month_id`, 전용 CHECK/UNIQUE를 제거합니다. V1 파일은 변경하지 않습니다.
- 항목 ID·이름·카테고리·금액·지급 참조는 유지됩니다. 과거 고정여유비도 실제 지급 기록이 없으면 미지급입니다.
- 예산 API의 `kind`/`automatic`을 제거합니다. 첫 월 준비는 빈 고정비 목록과 미입력 식비입니다.
- 고정비·내역 카테고리 영역 분리, 양수 식비, 예산 준비/완료 및 지난달 예산 수정 제한은 유지합니다.
- 새 여유비 공식은 모든 월에 동일합니다: 월 1일 기초 0원, 같은 월 전날 마감 + 오늘 식비 - 오늘 본인 지출.
- BE 요약 API 구현은 #20 후속입니다. 이번 변경으로 요약 API가 완성되는 것은 아닙니다.

### 개발 DB 전환 절차 (병합 후 수행)

1. 연결된 FE/BE 쓰기를 중지하고 DB 백업·복원 가능 여부를 확인합니다.
2. 기존 명시적 migration 환경변수 `MIGRATION_DB_URL`, `MIGRATION_DB_USERNAME=moneysheet_migration`, `MIGRATION_DB_PASSWORD`를 설정합니다. 값을 로그나 Git에 남기지 않습니다.
3. Java 21 환경에서 `./gradlew dbInfo dbValidate`로 V1 적용 상태와 V2 대기를 확인합니다.
4. `./gradlew dbMigrate` 실행 후 `./gradlew dbInfo dbValidate`로 V2 성공을 확인합니다. 일반 앱 실행으로 migration을 수행하지 않습니다.
5. FE #23과 BE #28 버전을 함께 전환하고 예산 조회/생성/편집·지급 참조를 확인한 뒤 쓰기를 재개합니다.
6. 이전 BE는 제거된 kind를 요구하므로 V2 뒤에 이전 바이너리만 되돌리지 않습니다. 실패 시 쓰기를 유지 중지하고 백업 또는 별도 검토한 전진 migration으로 복구합니다. MySQL DDL의 트랜잭션 롤백을 가정하지 않습니다.

검증용 V1→V2 테스트는 격리 Testcontainers DB만 사용합니다. 이 PR에서 실제 개발 DB에는 V2를 적용하지 않습니다.

## 메모 API — 이슈 #17

- `/api/v1/months/{month}/memos`: POST 생성(201), GET 목록(200).
- `/{id}`: GET 상세, PUT 일반 수정(200), DELETE 삭제(204).
- `/{id}/completion`: PUT 완료일 설정/덮어쓰기, DELETE 완료 취소. 두 작업 모두 메모 DTO를 200으로 반환합니다.
- 일반 입력은 date/time/title/amount/direction만 받습니다. 완료일은 별도 API로만 변경하며 별도 이력은 저장하지 않습니다.
- 로그인 본인의 해당 READY 월만 사용. 메모 기록은 지난달에도 수정할 수 있지만 다른 월로 이동할 수 없습니다. 예산 편집 제한과 구분합니다.
- 금액은 1~9,999,999,999원, 시각은 HH:mm. 완료일은 발생일 이상·같은 월이며 완료 상태의 발생일 수정에도 이 제약을 유지합니다.
- `GET ?date=2026-11-03&status=pending`: date 필수, status는 pending/completed/all(기본 pending). pending은 발생일<=선택일, 완료일 없음 또는 선택일 이후. completed는 완료일=선택일, all은 발생일=선택일.
- `limit` 기본50·최대100, 정렬은 발생일/시각/ID 내림차순. 반환 nextCursor는 같은 사용자·월·선택일·status에서만 사용. 서버 재시작 시 첫 페이지부터 다시 조회합니다.
- expenseTotal/incomeTotal은 페이지 전체가 아닌 필터 전체 합계입니다. total은 입금-지출, pendingMemoTotal은 status/페이지와 독립적인 선택일 활성 메모의 입금-지출 합계입니다.
- 완료·취소·수정·삭제를 행 잠금으로 직렬화합니다. 입력·완료 처리는 일반 거래를 자동 생성하지 않습니다.
- Swagger UI 도메인 선택의 `memos`에서 확인합니다. 실행 중인 이전 앱은 새 빌드로 재시작해야 새 그룹이 표시됩니다.
- Main 계산(BE #20)과 FE 실제 연결(FE #20)은 후속입니다. 이 작업에서 개발 DB migration이나 비밀 파일 변경은 수행하지 않습니다.

## 고정비 지급 API — 이슈 #18

- `/api/v1/months/{month}/fixed-payments`: POST 생성(201), GET 목록(200).
- `/{id}`: GET 상세·PUT 수정(200), DELETE 삭제(204).
- 입력은 date/time/title/amount/budgetItemId. 금액은 1~9,999,999,999원, 시각 HH:mm, 본인 READY 월의 항목만 사용합니다.
- 과거 월 지급 기록 수정은 허용하고 소속 월 이동은 금지합니다. 예산 자체의 지난달 수정 금지와 구분합니다.
- 같은 항목 수정은 합계에서 자기 기존 금액을 제외합니다. 같은 월 다른 항목 이동 시 대상의 다른 지급 합계만 검사하며, 실패하면 원본을 유지합니다.
- 예산 100,000원에 60,000원 지급 시 추가는 최대40,000원. 지급액이 예산과 같으면 완료, 수정/삭제로 줄면 잔여액을 다시 표시합니다.
- 모든 지급 생성/수정/삭제는 기존 BudgetService와 동일한 사용자 행 PESSIMISTIC_WRITE 잠금을 가장 먼저 취득합니다. 잠금 이전에 지급·예산을 읽지 않아 동시 지급 및 예산 축소/삭제 경합에서 오래된 snapshot을 사용하지 않습니다. v1은 같은 사용자의 다른 항목/월도 직렬화합니다.
- 실제 지급액 아래로 예산을 줄일 수 없고 지급 참조가 남은 항목은 삭제할 수 없습니다. 고정여유비도 일반 항목이므로 수동 지급 가능. 이전 ALLOWANCE_PAYMENT_FORBIDDEN 오류 코드는 레지스트리 호환용이며 사용하지 않습니다.
- 목록 `date`, `budgetItemId`는 선택적 필터. 생략 시 월 전체, 함께 지정하면 교집합. 항목 필터는 본인 해당 월 항목만 허용합니다.
- `limit` 기본50·최대100, 발생일/시각/ID 내림차순. 서명 nextCursor는 같은 사용자·월·날짜·항목 조건에서만 재사용하며 서버 재시작 시 첫 페이지부터 다시 조회합니다. 페이지 간 수정 snapshot은 보장하지 않습니다.
- expenseTotal/total은 필터 전체 지급액의 양수 합계, incomeTotal은0. 페이지 cursor/limit와 무관하며 JS 안전 정수 범위를 검사합니다.
- Swagger UI의 payments 그룹에서 확인합니다. 실행 중인 이전 BE는 새 빌드로 재시작해야 그룹이 표시됩니다.
- Main/여유비 계산, 일반 입금 자동 생성, 실제 은행 이체, FE 연결은 후속입니다. 실제 개발 DB·비밀 파일·기존 실행 서버를 변경하지 않습니다.

### Monthly 수익·그 외 지출 API (#19)

- `/api/v1/months/{month}/cash-flows`: POST 생성201, GET 목록200. `/{id}` GET·PUT200, DELETE204.
- `kind`는 `income`(Monthly 수익), `extraExpense`(기본예산 외 저축계좌 출금)입니다. 금액은 부호 없는 양수1..9,999,999,999원입니다.
- READY 월만 기록/조회합니다. 과거 READY 월의 실제 기록도 수정/삭제 가능하며, PUT은 소속 월과 종류를 유지합니다. 종류 변경 요청은 VALIDATION으로 거부합니다.
- 목록은 선택적 `date`와 `kind`의 교집합입니다. 생략하면 해당 월 전체, 정렬은 날짜·시각·ID 내림차순, limit 기본50/최대100입니다.
- `expenseTotal`/`incomeTotal`은 페이지가 아닌 전체 필터의 종류별 양수 합계, `total=incomeTotal-expenseTotal`입니다. 모든 합계는 JavaScript 안전 정수 범위를 검증합니다.
- cash-flow 전용 서명 커서는 사용자·월·날짜·kind에 결합됩니다. 서버 재시작 후에는 첫 페이지부터 재조회하며, 페이지 사이 수정 snapshot은 보장하지 않습니다.
- Monthly 수익/지출은 Main 거래·메모·고정비 지급을 자동 생성하거나 변경하지 않습니다. 기본예산 전달을 그 외 지출로 자동 중복 기록하지 않습니다.
- 이 API의 total은 수익−그 외 지출입니다. 고정비/식비 예산까지 차감한 Monthly 순증감 조회는 #20 후속이며 전체 통장 잔액을 뜻하지 않습니다.
- local Swagger UI에서 `cash-flows` 그룹으로 조회합니다. 실제 개발 DB·비밀 파일·기존 실행 서버·FE·Flyway SQL 변경은 없습니다.

### 홈·Daily·Monthly 요약 API (#20)

- `GET /api/v1/summaries/daily?date=yyyy-MM-dd`, `monthly?month=yyyy-MM`, `home?month=yyyy-MM`. 인증된 사용자 소유의 READY 예산만 읽습니다. GET으로 예산/기록을 생성하지 않으며 응답은 DTO 직접 반환 및 no-store입니다.
- 월1일 기초 여유비0. 오늘 마감 여유비=전날 마감+오늘 적용 식비−오늘 본인 지출+오늘 Daily 일반 입금입니다. 메모·고정비 지급·Monthly 수익/지출은 여유비에 영향이 없습니다.
- Main=오늘 마감 여유비+남은 식비(remainingFood)+조회일 활성 메모의 부호 합계입니다. 일반 입금은 여유비에 누적되므로 Main에서 다시 더하지 않습니다.
- 식비는 필수이며 공휴일과 관계없이 주중/토/일 설정을 사용합니다. THREE_INSTALLMENTS(threeInstallments)는1~10일/11~20일/21~월말로 나누며, remainingFood는 조회일 다음 날부터 해당 회차 마지막 날까지 합산합니다. 이 방식에서만 10일·20일·월말에 남은 회차 식비가0입니다.
- MONTH_START(monthStart)는1일에 월 식비 전액을 반영하며, remainingFood는 조회일 다음 날부터 월말까지 합산합니다. 10일·20일에도 이후 식비가 남고 월말에0이 됩니다. 지급 방식과 관계없이 여유비에는 당일 식비만 반영합니다.
- 식비 OFF 기능은 없습니다. DRAFT는 식비 미입력을 허용하고 READY는 주중·토·일 식비1~9,999,999,999원과 지급 방식이 필수입니다. 월별 잔액·메모 이월이나 고정여유비 자동 지급은 없습니다.
- 메모는 발생일≤조회일이고 완료일이 없거나 완료일>조회일일 때 활성입니다. 완료일 당일부터 Main에서 제외되며 과거 날짜에는 당시 활성 상태로 계산됩니다.
- Daily expenseTotal/incomeTotal은 선택일 Main 지출/입금 합계입니다. transactions는 해당 날짜 전체 내역, activeMemos는 해당 날짜의 모든 활성 메모, payments는 해당 날짜 지급 전체입니다. 배열은 목록 cursor/limit와 무관하며 임의로100개로 자르지 않습니다. 매우 큰 일자 응답의 UI 페이징 전환은 후속 계약 변경으로 다룹니다.
- Daily 지급의 paid/remaining/complete는 조회일까지 누적한 실제 지급액 기준입니다. 미래 지급으로 과거 날짜의 완료 상태를 바꾸지 않습니다. Monthly 예산의 지급 요약은 기존 월 전체 기록 기준입니다.
- Monthly totalExpense=고정비 예산+월식비 예산+Monthly 그 외 지출, net=Monthly 수익−totalExpense입니다. 실제 지급액을 예산 대신 사용하거나 Main 입금을 Monthly 수익으로 합산하지 않습니다. 전체 통장 잔액이 아닙니다.
- Home asOfDate는 Asia/Seoul 기준 현재 월이면 오늘, 과거 월이면 월말입니다. 해당 월 모든 날짜를 반환하며 미래 날짜에는 free 항목만 생략하고 입력 내역·지급·메모를 표시합니다. 미래 월 home은 FUTURE_MONTH_NOT_ALLOWED입니다.
- 달력 fixed/지출 금액은 음수, 입금은 양수, free는 부호 있는 여유비입니다. 활성/완료 메모는 금액과 구분한 count로 표시합니다. 홈 expense는 Monthly totalExpense와 같습니다.
- 월 데이터는 DB에서 날짜/종류/메모 활성 기간별 그룹 합계로 읽어 날짜별 쿼리 반복을 피합니다. Daily 지급 누적액도 항목별 일괄 집계합니다. 조회는 동일한 읽기 전용 트랜잭션에서 수행하며 합계와 중간 계산도 JS 안전 정수 범위를 검증합니다.
- local Swagger UI의 `summaries` 그룹으로 확인합니다. 별도 DB migration·기존 실행 서버 교체·FE API 연결은 하지 않습니다.


## 계정 관리 (#21)

- `PATCH /api/v1/me`: 닉네임만 수정하며 기존 세션을 유지합니다.
- `PUT /api/v1/me/password`: 현재 비밀번호 확인 후 변경합니다. 모든 기존 세션은 새 인증 요청 시 거부되며 현재 세션과 쿠키도 종료됩니다.
- `POST /api/v1/me/deletion`: 현재 비밀번호 확인 후 본인 기록·예산·카테고리·계정을 하나의 트랜잭션에서 즉시 삭제합니다. 실패 시 전체 롤백합니다.
- 세 요청은 로그인과 CSRF가 필요합니다. 현재 비밀번호 오답 `INVALID_CREDENTIALS`는 세션을 종료하지 않습니다. 새 비밀번호는 기존 가입 정책(10~20 코드포인트·공백 보존)을 따릅니다.
- 변경 전 **V3__account_session_version.sql**을 기존 명시적 `dbInfo` → `dbMigrate` → `dbValidate` 절차로 적용합니다. 기존 V1/V2는 수정하지 않았으며 일반 앱 기동은 마이그레이션을 실행하지 않습니다. 기존 개발 DB에는 자동 적용하지 않습니다.
- `users.session_version`은 세션 내부 값이며 공개 Profile 응답에 포함하지 않습니다. 비밀번호 변경이 커밋되면 이전 버전 세션은 유효하지 않습니다. 쓰기는 사용자 행 잠금 후 버전을 다시 확인해 대기 중이던 요청도 차단합니다.
- Swagger UI의 `auth` 그룹에서 `/me` 하위 API를 확인할 수 있습니다. 백업에서 탈퇴 데이터 재복원 방지 절차는 운영 단계에서 별도 구성합니다.
## 저장 재시도 중복 방지 — 이슈 #41

이후 가입 이메일 인증은 [UR08 실행·API 안내](docs-email-verification.md)를 참고합니다. V7은 기존 계정만 일회성 인증 완료 처리하고 신규 가입은 이메일 증명을 요구합니다. 실제 SMTP 비밀값 설정·수신 확인과 기존 DB migration은 별도입니다.

- 내역·메모·고정비 지급·Monthly 기록·고정비 항목 추가POST는 선택적 `Idempotency-Key` UUID 헤더를 받습니다. 키 없는 기존 호출은 유지되며 중복 방지 보장은 키를 전달한 요청에 적용됩니다.
- 같은 사용자·키·작업·월·정규화 입력을 재전송하면 새 기록을 만들지 않고 기존ID의 현재DTO를201로 반환합니다. 다른 입력/월/작업에 키를 재사용하면409, 원본 삭제 후에는404이며 재생성하지 않습니다. 서로 다른 정상 요청은 입력이 같아도 새 키로 별도 저장합니다.
- 사용자 행 잠금 아래 원장 생성과 요청 메타데이터를 같은 트랜잭션으로 저장합니다. 세션 버전·CSRF·소유권 검사를 유지합니다. 실패는 함께 롤백하고 탈퇴 시 이력도 삭제합니다. 원문/응답 스냅샷은 저장하지 않고 해시·작업·월·생성ID만 보관하며 자동 만료하지 않습니다.
- **V6__idempotent_writes.sql**이 필요합니다. V1~V5는 수정하지 않았으며, 이번 PR에서 기존 개발 DB에V6를 적용하지 않습니다. 병합 후 별도 승인·백업·명시적 마이그레이션·검증 절차로 적용해야 합니다. 일반 앱 시작은DB 변경을 실행하지 않습니다.
- 검증: 기존 빠른 테스트와 IdempotentWritesTest, 실제 MySQL IdempotencyIntegrationTest의5개 생성 경로·동시 요청·충돌·수정/삭제·롤백·탈퇴 정리를 확인합니다. 실제 응답 유실 브라우저 회귀는 FE #43과 함께 격리 환경에서 수행합니다.

## 식비 필수 설정·지급 방식 (#51)

- Food의 enabled 필드를 제거했습니다. 요청/READY 응답은 paymentMode(threeInstallments/monthStart)와 weekday/saturday/sunday 양수3종이 필수입니다. 이전 enabled 포함 요청·누락/null·0원·음수·소수·문자·boolean·상한 초과는400 VALIDATION입니다.
- DRAFT의 FoodDraft는 지급 방식과 세 금액 모두null 또는양수를 반환합니다. 준비만으로 READY로 전환하지 않습니다. 고정비 없이 items:[]와 유효한 식비만 저장해도 READY가 됩니다.
- 지급 방식은1일 전액 또는1·11·21일 분할입니다. 분할 회차는1~10일/11~20일/21일~월말이고, 월 합계 및지급3슬롯 구조는 유지합니다.
- food-budget PUT은 READY 현재 월 전체에 적용합니다. 예산/기록 API 경로·세션/CSRF·오류 형식은 유지하며 미완료 예산은409 BUDGET_NOT_READY입니다.
- **V10__mandatory_food_budget.sql**은 food_enabled 및의존CHECK를 제거하고 READY 식비3종필수 CHECK를 설정합니다. V1~V9를 수정하지 않으며 미입력 READY 행이 있으면 migration이 실패합니다. 자동 금액 보정·기록 삭제·baseline/repair는 하지 않습니다.
- 적용 순서: FE/BE 쓰기 중지→백업·V9/데이터 점검→명시 V10→새 BE→대응 FE→기본흐름 검증. MySQL DDL의 전체 트랜잭션 롤백을 가정하지 않습니다. 일반 앱 시작은 migration을 실행하지 않습니다.
- 기존 OFF/구버전 FE 호환은 제공하지 않습니다. 이 PR에서 실제 개발 DB에는 V10을 적용하지 않으며 FE의 OFF UI/파서/설정 안내는 후속 작업입니다. 현재 개발 FE를 새 BE에 바로 연결하면 enabled 요청이 거부될 수 있습니다.
- 검증 범위는 PR의 실제 실행 결과를 따릅니다. 단위 테스트 외에 BudgetIntegrationTest, SummaryIntegrationTest, AccountIntegrationTest, MandatoryFoodMigrationTest가 빈 고정비·복사/실패 보존·회차 경계·V9→V10 보존/실패를 다룹니다.

## 프로필 사진 API (V9)

`GET/PUT/DELETE /api/v1/me/avatar`는 본인 전용입니다. PUT은 CSRF + multipart `file`(JPEG/PNG 최대5MiB), 성공 시 갱신 Profile을 반환합니다. GET은256×256 JPEG·no-store/nosniff이며 사진 없음은404입니다. DELETE는 사진 없음도200 Profile(avatarUrl=null)입니다. 기존204 삭제와 구분합니다. Profile의 avatarUrl은 버전이 붙은 본인 상대 URL이며 사진 변경은 로그인 세션을 유지합니다.

서버가 실제 이미지 형식·해상도(최대변8192px/24MP)를 검사하고 중앙 정사각형 JPEG로 재인코딩합니다. 원본·파일명·메타데이터는 저장하지 않습니다. 입력5MiB/요청6MiB 제한 초과는413 VALIDATION/file, 잘못된 이미지는400 VALIDATION/file입니다. 동시 정규화는2개로 제한하고 초과는429/Retry-After입니다.

해상도는 **총2400만 화소 이하이면서 가로·세로가 각각8192px 이하**여야 합니다. 예를 들어9000×2000px 사진은1800만 화소지만 가로 제한을 초과하므로400 VALIDATION/file로 거부됩니다. 전체 화소 수와 별개로 이미지 디코더가 처리하는 한 변의 크기도 제한하기 위한 방어 조건입니다. 이런 사진은 가로·세로를 줄인 뒤 다시 업로드해 주세요.

V9는 users.avatar_version과 user_profile_images(BLOB)를 추가합니다. 원장·예산 데이터는 변경하지 않습니다. 사진과 버전은 같은 트랜잭션으로 갱신하고 회원 탈퇴 시 사진도 삭제됩니다. 새 스키마가 필요하므로 배포 순서는 백업 → 명시적 V9 적용 → BE → FE입니다. 일반 앱 실행은 migration을 수행하지 않습니다. 이번 구현 검증은 격리 MySQL을 사용하며 실제 개발 DB V9는 적용하지 않았습니다.


## 첫 관리 월 식비 시작일 (#53)

budget-preparation은 foodStartDate와 foodStartDateEditable을 반환합니다. 최초 월은 서울 기준 오늘을 제안하며 해당 월1일~오늘을 선택합니다. 이후 월은1일로 고정하고 전달 날짜는 복사하지 않습니다. budget-setup은 items·food와 함께 foodStartDate를 필수로 받습니다. 준비/저장은 기존 사용자 잠금 아래 처리하며 저장 시 첫 월 여부를 재검사합니다.

시작일은 최초 READY 저장 후 변경할 수 없습니다. 기존 food-budget 요청에는 날짜를 받지 않으며 날짜를 보내면400 VALIDATION입니다. READY setup 재시도는 기존409 CONFLICT입니다. 금액/지급 방식 수정은 저장된 시작일 이후 기간 전체에 적용합니다.

시작일 이전 식비와 지급분만0이며 이전 거래·일반 입금·활성 메모·실제 잔액 입력은 제한하지 않습니다. 여유비는 월1일0에서 기존 기록을 누적하므로 시작일에 강제로 초기화하지 않습니다. Daily/Monthly/Home 및 예산 응답에 foodStartDate를 포함합니다. 분할은1~10/11~20/21~월말, 전액은시작일~월말 합계이며 고정비는 일할 계산하지 않습니다.

V11__food_start_date.sql은 기존 READY를 월1일로 보존하고 DRAFT는null로 둡니다. 월 경계 및 READY 날짜 필수 CHECK를 추가하며 과거 migration은 바꾸지 않습니다.

개발 DB 적용 이력(2026-11-24): 구현 revision `89a8669` 기준으로 사용자 승인·전체 백업 후 V11을 적용했습니다. `dbInfo`·`dbMigrate`·`dbValidate` 통과, 기존12개 테이블의 유지 컬럼 내용·행 수 보존, READY 시작일=월1일/DRAFT=null 및 신규 CHECK를 확인했습니다. 최신 BE의 JPA 검증·CSRF·Swagger 필수 foodStartDate도 확인했습니다. 이 시점 FE는 가동하지 않아 실제 화면 연동 검증은 별도입니다.

다른 환경 또는 향후 전환: 대상 DB의 실제 Flyway 이력과 적용 revision을 먼저 확인하고 별도 승인·백업·명시적 `dbMigrate`/`dbValidate` 절차를 따릅니다. 일반 앱 시작에서는 migration을 수행하지 않습니다. 새 setup 계약은 구 FE와 호환되지 않으므로 FE 변경과 함께 전환해야 합니다.


### #55 가입·프로필 입력 정책

- 가입 및 새 비밀번호는 10~20 Unicode 코드포인트이며 공백을 그대로 보존합니다. 기존 긴 비밀번호는 로그인·현재 비밀번호 확인에서 128 코드포인트까지 사용할 수 있습니다.
- 닉네임은 앞뒤 공백을 제거하고 표시용 대소문자를 유지합니다. 가입·프로필 수정 모두 영문 대소문자를 구분하지 않고 중복을 거부합니다. 본인 이름의 대소문자 변경은 허용합니다.
- 중복 닉네임은 `409 CONFLICT`와 `nickname` 필드 오류로 반환합니다. 이메일 중복은 기존 `EMAIL_ALREADY_EXISTS`입니다. 동시 요청의 최종 방어는 V12의 `uq_users_nickname_key`입니다.
- V12는 MySQL `LOWER(nickname)` 생성 컬럼을 바이너리 비교합니다. 내부 공백·악센트·전각 문자는 구분하며, 조회에서도 동일한 MySQL LOWER를 사용합니다. 생성 컬럼에는 애플리케이션이 값을 쓰지 않습니다.
- **적용 전:** 백업 후 다음 SQL로 기존 중복을 확인합니다. 결과가 있으면 사용자와 해결한 뒤 적용하며 자동으로 이름을 변경하지 않습니다.

```sql
SELECT LOWER(nickname) COLLATE utf8mb4_0900_bin AS nickname_key, COUNT(*) AS duplicates
FROM users GROUP BY nickname_key HAVING COUNT(*) > 1;
```

- 중복 시 V12의 단일 InnoDB ALTER는 실패하며 기존 사용자 데이터는 그대로입니다. 중복 해결·스키마 확인 후 실패한 Flyway 이력 유무를 확인하고, 필요한 경우에만 통제된 repair 후 dbMigrate를 재실행합니다. 일반 앱 실행으로 마이그레이션하지 않습니다.
- 비밀번호 재입력·일치 확인은 FE에서 처리하며 API·DB에 확인용 비밀번호를 추가하지 않습니다. 닉네임 사전 확인용 별도 API도 추가하지 않습니다.


### #57 로그인 유지 — 데이터·발급 기반

로그인 입력에 rememberMe를 추가하며 생략false, 명시null/잘못된 타입은 거부합니다. 선택 시 MS_REMEMBER(HttpOnly·SameSite=Lax·Path=/·운영Secure) 쿠키와 SHA-256 검증값을 발급합니다. selector16바이트·validator32바이트 난수를 사용하며 원문 증명은 DB/로그에 저장하지 않습니다. 초기 만료는 발급+30일이며 앱 진입(entry=true)에서 유효한 증명을 현재+30일로 갱신합니다. 일반 요청/복원은 연장하지 않습니다. V13은 신규 remember_login_tokens 테이블입니다. 기존V12는 변경하지 않습니다. 실제 개발 DB 적용은 별도 승인·백업 절차가 필요합니다. 일반 세션30분/12시간 정책은 유지합니다.


### #57 세션 복원·증명 교체

POST /api/v1/auth/session은 본문 없이 MS_REMEMBER 쿠키·CSRF로 호출합니다. entry 생략/false에서 유효한 세션은 그대로 Profile만 반환하고 세션이 없으면 증명 교체·새 세션·Profile을 반환합니다. entry=true는 기존 세션이 있어도 해당 세션과 현재 MS_REMEMBER 증명을 검증한 후 회전·만료 갱신합니다. 직전 증명은 교체 후10초 동안 중복409 CONFLICT로 구분하며 재인증하지 않습니다. 유예 이후/무효/만료/폐기는401입니다. 실패401/409에서 Set-Cookie로 유지 쿠키를 지우지 않습니다. 교체 응답이 완전히 유실되면 비밀번호 재로그인이 필요할 수 있습니다. 앱 진입 시 만료는 현재 시각+30일로 갱신하며, 일반 복원/업무 호출에서는 기존 만료를 유지합니다. 이미 만료/폐기된 증명은 진입으로 되살리지 않습니다. 복원 IP 제한은 분당30회 독립 버킷입니다. 복원 성공 후 FE는 CSRF를 다시 취득하며 금융 쓰기를 임의 재전송하지 않습니다.


### #57 폐기·세션 연결·검증 경계

- 로그아웃은 익명 상태에서도 CSRF 확인 후 204로 처리합니다. 신뢰할 수 있는 세션 소속 또는 현재/직전 증명을 검증해 현재 브라우저의 증명을 폐기하고, JSESSIONID·MS_REMEMBER 쿠키를 제거합니다. selector만으로는 폐기하지 않습니다.
- 비밀번호 변경 시 session_version 증가와 전체 증명 폐기를 같은 트랜잭션에서 수행합니다. 탈퇴 시 V13의 사용자 FK CASCADE로 증명도 제거합니다. 복원·로그아웃은 사용자→증명 순서로 잠그며 계정 전환 시 사용자 ID 순으로 잠급니다.
- 유지 증명에 연결된 세션은 요청마다 사용자 버전·증명 소속·폐기·30일 만료를 확인합니다. 업무 쓰기는 사용자 잠금 획득 후에도 증명을 재검사하므로 로그아웃 이전에 대기하던 쓰기로 데이터가 저장되지 않습니다. 일반 세션에는 증명 조회를 추가하지 않습니다.
- 만료/폐기 데이터는 서버 시작 1시간 후부터 매시간 500행씩 별도의 짧은 트랜잭션으로 반복 삭제하며, 삭제 건수가 500행 미만이면 종료합니다. 정리 여부와 무관하게 만료·폐기 증명은 즉시 거부합니다.
- 검증: Windows `test`, `compileIntegrationTestJava`, `bootJar`; Ubuntu 격리 Testcontainers MySQL의 AuthIntegrationTest·AccountIntegrationTest. 실제 개발 DB의 V13 적용·FE 체크박스/복원 연결·모바일 재방문 검수는 별도 후속 작업입니다.


### #22 운영 컨테이너 기반

저장소 루트 Dockerfile은 app/migration 두 타깃을 제공합니다. [운영 Compose·비밀 파일·명시적 migration·네트워크 및 검증](deploy/production/README.md)을 참고하세요. 개발 DB와 분리된 운영 기반이며 실제 공개 배포/CD는 후속 작업입니다.


## 신규 가입 동의 및 연령 확인 (#62)

`POST /api/v1/auth/signup` 성공 응답은 기존 201 Profile입니다. 다음 필수값을 새 FE와 함께 배포해야 합니다.

```json
{
  "email": "user@example.com",
  "nickname": "nickname",
  "password": "your-password",
  "verificationToken": "이메일 확인에서 반환된 43자 증명",
  "privacyAgreed": true,
  "privacyPolicyVersion": "2026-12-01",
  "termsAgreed": true,
  "termsVersion": "2026-12-01",
  "ageConfirmed": true
}
```

- `ageConfirmed`는 만 14세 이상이라는 자기 확인입니다. 실제 나이 인증·Google 로그인·생년월일 수집은 포함하지 않습니다.
- 동의 누락/null/false와 문서 버전 불일치는 400 `VALIDATION` 및 해당 이름의 `fieldErrors`로 반환합니다. 실패 시 이메일 증명은 소비하지 않습니다. 클라이언트 시각은 받지 않고 세 동의/확인 시각은 같은 서버 UTC 시각으로 저장합니다.
- V14는 `users.terms_version`, `terms_agreed_at`, `age_confirmed`, `age_confirmed_at`을 nullable로 추가합니다. 기존 개인정보 동의 버전/시각을 변경하지 않고, 기존 계정의 새 기록은 NULL(미확인)로 남깁니다. 가입 검증은 신규 가입에만 적용하며 기존 사용자 로그인을 차단하지 않습니다.
- 배포 순서: 백업 및 별도 승인 → V14 명시적 적용 → BE 및 FE #91 가입 계약을 함께 반영 → 가입 검수. 기존 FE의 새 필드 없는 가입 요청은 거부됩니다. 이 변경 작업에서는 개발/운영 DB 적용을 수행하지 않습니다.
- 기본 문서 버전은 둘 다 `2026-12-01`입니다. 설정 `moneysheet.auth.terms-version`과 `moneysheet.auth.privacy-policy-version` 변경 시 FE 문서 및 전송 버전도 일치시켜야 합니다. 과거 동의 기록을 현재 문서 동의로 해석하지 않습니다.
- 개인정보 보관 기한·백업 삭제·SMTP/외부 폰트 고지는 별도 운영 사실 확인이 필요합니다. 이 API가 해당 운영 정책을 구현하거나 검증하지는 않습니다.

검증: Windows `test compileIntegrationTestJava bootJar`, Ubuntu 격리 MySQL `AuthIntegrationTest`, `AccountIntegrationTest`, `SignupConsentMigrationTest`. 시험용 DB만 사용하며 실제 DB에 접속하거나 변경하지 않습니다.

2026-12-01 검증 결과: Windows 단위 테스트 269건, 통합 테스트 컴파일, bootJar 성공. Ubuntu 격리 MySQL 통합 30건 중 29건 통과 후 기존 마이그레이션 이력 기대값(V13 → V14)을 보완했고, 실패한 1건만 재실행하여 통과했습니다. V13 기존 동의값/시각 보존, V14 재적용 방지, 신규 확인 기록 저장 및 가입 트랜잭션 롤백을 검증했습니다. 실서버 FE–BE 연동 및 V14 실제 DB 적용은 미수행입니다.


## 결제수단 데이터 기반 — BE #64 1차

- V15는 계정별 결제수단과 내역·메모·고정비 지급의 nullable 참조를 추가합니다. 기존 기록의 금액·날짜·결제수단 미지정 상태를 보존합니다.
- 기존 사용자는 V15에서 신용카드·체크카드·현금을 한 번 생성합니다. 신규 가입은 사용자와 기본 목록을 같은 트랜잭션에서 저장합니다.
- 초기화 상태를 저장하므로 기본 항목의 이름을 변경한 뒤 원래 이름이 다시 생성되지 않습니다. 사용자 삭제 시 해당 결제수단도 DB FK CASCADE로 정리됩니다.
- 결제수단 관리 API와 기록 요청 필수 검증은 후속 커밋에서 구현합니다. 이 단계의 기존 기록 API·계산식은 유지됩니다.
- V15 적용부터 새 BE 전환까지는 가입 요청을 잠시 중지합니다. 구 BE는 기본 목록을 생성하지 않으므로 이 구간에 가입한 사용자의 누락을 방지하기 위한 절차입니다.
- 최신 앱의 JPA 매핑에는 V15가 필요합니다. 개발·운영 DB 적용은 백업과 승인 후 전용 migration 명령으로 수행합니다.
- 빠른 테스트는 `test`, 격리 MySQL 검증은 `integrationTest --tests '*PaymentMethodIntegrationTest' --tests '*SignupConsentMigrationTest'`로 실행합니다.


## 결제수단 관리 API — BE #64 2차

- `GET /api/v1/payment-methods?direction=expense`는 해당 방향의 본인 목록을 `{items: [{id, name, direction}]}`로 반환합니다. `direction`은 필수이며 `expense`(지출) 또는 `income`(입금)을 지정합니다. 이름·ID 오름차순이며 응답 ID는 문자열입니다.
- `POST /api/v1/payment-methods`는 `{name: "현금", direction: "expense"}`으로 생성하거나 동일 방향·정규화 이름의 기존 항목을 재사용하고 200을 반환합니다. 본문의 `direction`은 필수이며 `expense` 또는 `income`을 지정합니다.
- `PATCH /api/v1/payment-methods/{id}`는 기본 항목을 포함한 이름을 수정하고 ID를 유지합니다. 다른 항목과 중복이면 409 CONFLICT/name, 타인·미존재 ID는 404입니다.
- 이름은 Unicode 앞뒤 공백 제거 후 1~100자이며 내부 공백을 유지합니다. 대소문자 무시 비교 키도 100자를 넘을 수 없습니다.
- 생성·수정은 사용자 행 잠금으로 직렬화합니다. 세션 인증·쓰기 CSRF·no-store 응답과 기존 ApiError 규격을 적용합니다.
- local Swagger UI의 `payment-methods` 그룹에서 확인할 수 있습니다. 기록 요청의 결제수단 필수 검증은 3차 작업입니다.


## 기록 결제수단 연결·필수 검증 — BE #64 3차

- 내역(지출·일반 입금)과 고정비 지급의 POST/PUT에는 `paymentMethodId`가 필수입니다. 누락·NULL은 400 VALIDATION과 paymentMethodId 필드 오류입니다.
- 메모는 선택 입력입니다. 전체 수정에서 생략하거나 NULL로 보내면 선택이 해제됩니다. 완료·완료 취소는 저장된 결제수단을 유지합니다.
- 전달된 ID가 없거나 타인 소유이면 404입니다. 기록 쓰기의 기존 사용자 행 잠금 안에서 소유권을 검증합니다.
- 단건·목록·Daily 요약의 기록에 paymentMethodId를 반환합니다. 기존 미지정 기록은 NULL로 조회·삭제할 수 있으며 내역·지급을 수정 저장할 때는 선택이 필요합니다.
- 결제수단 참조를 바꾸어도 금액 계산식은 유지됩니다. 기본 목록 이름 수정은 ID를 유지하므로 기존 연결에도 반영됩니다.
- FE 구현 완료 및 요청 필드 확인에 따라 기본 필수 검증은 활성화입니다. `PAYMENT_METHODS_REQUIRED=true`가 기본이며, local Swagger도 실행 설정에 맞춰 필수 여부를 표시합니다.
- 구 FE 전환이 필요한 경우에만 BE 프로세스 환경에 `PAYMENT_METHODS_REQUIRED=false`를 명시합니다. 이는 내역·지급의 누락/NULL만 허용하고 제공된 ID의 소유권 검증은 유지합니다. 컨테이너 사용 시 해당 환경변수를 컨테이너에도 전달해야 합니다. 새 FE 배포 후 true로 재시작하고 미선택 400을 확인합니다.
- 구 FE로 롤백할 때는 먼저 호환 모드를 준비합니다. DB 컬럼·기존 연결을 삭제하거나 적용한 V15를 수정하지 않습니다. 실제 DB 적용과 운영 재시작은 별도 승인 절차입니다.
- 이전 버전에서 저장한 Idempotency-Key 재시도는 paymentMethodId가 미지정일 때 기존 요청 해시와 일치하도록 유지합니다. 저장된 요청의 재시도는 기존 리소스를 조회하며, 선택을 바꾼 같은 키의 재사용은 409입니다. 새 기록 생성과 전체 수정에는 현재 필수 규칙이 적용됩니다.
- 기존 통합 시나리오의 결제수단 없는 fixture는 명시적 호환 모드에서 유지합니다. PaymentMethodIntegrationTest는 필수 모드에서 생성·수정·소유권·미지정 기록·메모 완료/해제·Daily 요약과 계산 결과 보존을 검증합니다.


## 월별 분석 API — #66

Swagger UI의 `analysis` 그룹에서 다음 GET API를 확인할 수 있습니다. 세션 인증을 적용하고 성공 응답은 공통 래퍼 없이 DTO와 `Cache-Control: no-store`를 반환합니다.

| 경로 | 조회 내용 |
| --- | --- |
| `/api/v1/analysis/months` | 본인이 생성한 월 목록, 최신순. `draft`/`ready` 상태 포함 |
| `/api/v1/months/{month}/analysis` | 기존 Monthly 예산 요약 + 내역 지출·고정비 실제 지급의 결제수단별 합계 |
| `/api/v1/months/{month}/analysis/transactions?direction=expense&groupBy=category` | 내역 분석. direction은 `expense`/`income`, groupBy는 `category`/`paymentMethod` 필수 |
| `/api/v1/months/{month}/analysis/fixed-payments?groupBy=budgetItem` | 고정비 분석. groupBy는 `budgetItem`/`paymentMethod` 필수 |

- 조회로 월·예산을 만들지 않습니다. 목록이 없으면 빈 배열이며, 상세 조회의 미생성·미준비 월은 기존 `409 BUDGET_NOT_READY`입니다.
- 분석은 선택 월 전체를 집계합니다. 같은 월의 미래 날짜 기록도 포함하며, 사용자·월·입출금 방향을 구분합니다.
- 월 현황의 예산 합계는 기존 Monthly 계산식을 유지합니다. 별도 실제 사용액은 **내역 지출 + 고정비 지급**이며 일반 입금·메모·Monthly 수입/그 외 지출은 제외합니다.
- 그룹은 이름 대신 ID로 묶고 금액 내림차순, 동률이면 ID 숫자 오름차순(NULL 마지막)으로 정렬합니다. 삭제된 분류는 `id:null`, 카테고리는 ‘미분류’, 결제수단은 ‘미지정’에 포함합니다.
- 고정비 항목별 분석에는 미지급 항목도 포함합니다. 결제수단별 행은 실제 지급액만 표시하므로 행의 `budget`과 `remaining`은 null입니다. 전체 예산·지급·잔액은 별도 합계로 반환합니다.
- 금액은 안전한 정수 범위 안에서 반환하며 집계 범위 초과는 `409 AMOUNT_RANGE_EXCEEDED`입니다. 한 응답의 조회는 같은 읽기 전용 트랜잭션에서 수행합니다.
- 신규 GET 확장이며 DB migration과 기존 쓰기 API 변경은 없습니다. 분석 화면 연결은 별도 FE 작업입니다.

검증: Windows에서는 `gradlew.bat test --tests "*AnalysisServiceTest" --tests "*AnalysisMvcTest" bootJar`, 격리 MySQL 환경에서는 `./gradlew integrationTest --tests "*AnalysisIntegrationTest"`를 사용합니다. 통합 테스트는 Testcontainers 시험 DB를 생성하며 개발·운영 DB를 사용하지 않습니다.

## 배너 관리자 API (BE #68)

사용자 배너 조회와 내부 관리자 API를 제공합니다. 기본값은 **비활성**이며, 이 코드 병합만으로 배너·관리자 권한·관리자 포트를 만들거나 기존 FE 배너를 교체하지 않습니다. Flyway V18은 별도 명시적 적용이 필요합니다.

### 접근과 운영 준비

- 사용자 GET은 로그인 없이 허용합니다. 관리자 API는 실제 내부 connector의 로컬 포트, 직접 로그인 세션, 매 요청의 활성 `admin_memberships`를 모두 검사합니다. 사용자 헤더·Tailscale 연결·FE 표시만으로 관리자 권한을 주지 않습니다.
- 기존 로그인·CSRF·로그아웃을 재사용합니다. 관리자 변경에는 CSRF가 필요하고, 자동 로그인 복원으로 만든 세션은 관리자 API에서403입니다. 관리 UI에서는 로그인 유지를 사용하지 않습니다.
- 관리자 회원가입·권한 변경 API는 없습니다. 이메일 인증을 마친 **별도 관리 계정**을 운영자가 명시적으로 지정합니다. 권한 부여/회수는 기존 세션 버전을 증가시키므로 다시 로그인해야 합니다.
- `BANNERS_ENABLED=false`, `BANNER_ADMIN_PORT=0`이 기본입니다. 비활성 사용자 목록은 새 테이블·볼륨을 조회하지 않고 빈 목록을 반환합니다.
- 내부 리스너를 켤 때 `BANNER_ADMIN_PORT`는 일반 앱 포트와 달라야 합니다. `BANNER_ADMIN_BIND_ADDRESS` 기본값은 loopback입니다. Private 운영 구성에서 별도 내부 HTTPS 출처·Tailscale 전용 경로·공개 프록시의 `/admin` 및 `/api/v1/admin` 차단을 먼저 준비해야 합니다. 이 PR에서 공개 포트/방화벽/프록시를 변경하지 않습니다.
- `BANNER_STORAGE_ROOT`는 BE만 쓰는 전용 영구 볼륨입니다. 기본 `/var/lib/moneysheet/banners`, `BANNER_MAX_STORAGE_BYTES` 기본128MiB입니다. 업로드 디렉터리를 프록시 정적 경로로 공개하지 않습니다. 심볼릭 링크 경로는 거부합니다.
- `BANNER_ALLOWED_EXTERNAL_HOSTS`는 쉼표로 구분한 정확한 소문자 HTTPS 호스트 허용 목록이며 기본은 비어 있습니다. 와일드카드·IP·사용자정보·비표준 포트는 허용하지 않습니다. 서버는 외부 링크를 방문하거나 이미지를 다운로드하지 않습니다.

적용 순서: 운영 DB/이미지 백업 계획 확정 → V18 명시적 migrate/validate → 전용 볼륨·내부 HTTPS/Tailscale 접근·공개 차단 준비 → 관리 계정 생성/이메일 인증 → 권한 부여 → 직접 로그인과 접근 거부 검수 → 명시적 기능 활성화. 개발·운영 DB 마이그레이션과 관리자 생성은 구현 검증에 포함하지 않습니다.

운영자 도구는 migration 런타임에만 들어갑니다. 대상 DB와 migration 계정의 환경변수는 기존 안전한 주입 방식을 사용하며, 비밀번호를 명령행 인자로 넣지 않습니다.

```bash
# MIGRATION_DB_URL / MIGRATION_DB_USERNAME=moneysheet_migration / MIGRATION_DB_PASSWORD 필요
./gradlew adminAccess --args='grant 123'
./gradlew adminAccess --args='revoke 123'
# migrationDist를 사용하는 운영자는 같은 런타임의 명시적 CLI를 사용
java -cp 'classes:lib/*' com.danielhw99.migration.AdminAccess grant 123
```

`123`은 예시 ID입니다. 확인된 관리 전용 계정 ID만 지정합니다. 이미 같은 권한 상태면 변경하지 않으며, 권한 변경 이력은 사용자 비밀번호·토큰 없이 기록합니다.

### API와 데이터

| 접근 | Method / 경로 | 동작 |
|---|---|---|
| 사용자 | `GET /api/v1/banners?placement=home` | home/daily의 현재 배너와 nextChangeAt, no-store |
| 사용자 | `GET /api/v1/banners/{id}/image` | 현재 노출 이미지, 무결성/노출 검증 후 ETag/304, no-cache·nosniff |
| 관리자 | `GET /api/v1/admin/me` | 관리자 확인·권한·이미지/링크 제한 |
| 관리자 | `GET /api/v1/admin/banners` | ID 내림차순 커서 페이지, limit20/최대100, includeArchived=false |
| 관리자 | `GET /api/v1/admin/banners/{id}` | 편집 상세 |
| 관리자 | `POST /api/v1/admin/banners` | 비활성 초안201, JSON data + 선택 file |
| 관리자 | `PUT /api/v1/admin/banners/{id}` | 최신 version·전체 필드·선택 이미지 묶음 저장 |
| 관리자 | `PATCH /api/v1/admin/banners/{id}/visibility` | version/enabled 게시·중단 |
| 관리자 | `GET /api/v1/admin/banners/{id}/image` | 관리자 이미지 미리보기, no-store |
| 관리자 | `DELETE /api/v1/admin/banners/{id}?version=7` | 논리 삭제204, 재삭제404 |
| 관리자 | `GET /api/v1/admin/banners/{id}/changes` | 생성·수정·게시·중단·삭제 감사 이력, 삭제 후에도 조회 가능 |

POST/PUT은 `multipart/form-data`, `data` 파트의 Content-Type은 `application/json`입니다. POST는 enabled/id/version/관리자 ID를 받지 않습니다. PUT은 version과 enabled를 포함한 전체 편집 필드가 필요하며 file 생략 시 이미지를 유지합니다. 구조화된 target은 아래 중 하나입니다.

```json
{"title":"레트로 모드 소개","description":"화면 설정에서 확인하세요.","imageAlt":"레트로 모드 배너","kind":"announcement","placements":["home","daily"],"displayOrder":0,"startsAt":null,"endsAt":null,"target":{"type":"screen","screen":"displaySettings"}}
```

- 앱 소식(announcement): `screen/displaySettings`, `releaseNotes/version(x.y.z)`, `install`. 외부 광고(advertisement): `external/url(허용 HTTPS 호스트)`만 허용합니다. 다른 타입의 불필요한 필드·알려지지 않은 요청 필드는 거부합니다.
- title1~80자, description0~300자, imageAlt1~200자, displayOrder0~999, placements는 home/daily의 중복 없는 비어 있지 않은 배열입니다.
- 이미지 없는 초안도 저장할 수 있지만 게시할 수 없습니다. 초안과 게시 후 중단 상태는 최초 게시 시각으로 구분합니다. 삭제/비활성/예약/만료 상태를 사용자 목록에서 제외합니다.
- 예약 입력은 오프셋 있는 ISO8601, 저장/응답은 UTC이며 기간은 `[startsAt, endsAt)`입니다. 공개 목록은 순서→ID 오름차순이며, nextChangeAt은 해당 위치 정상 이미지의 다음 예약 경계입니다. FE가 재조회하지 않은 기존 화면의 즉시 제거는 보장하지 않습니다.
- 위치별 동시 게시 상한은10개입니다. DB 제어 행을 잠가 여러 관리자의 게시·기간/위치 변경을 직렬화합니다. PUT/PATCH/DELETE는 최신 version과 다르면409이며 기존 값이 유지됩니다.
- POST는 기존 UUID Idempotency-Key를 지원합니다. JSON+원본 파일 SHA-256이 같으면 기존 ID를 반환하고 파일을 중복 저장하지 않습니다. 기존 영수증 테이블의 기술적 month_start 범위는2000-01-01 고정이며 금융 예산과 연결되지 않습니다.
- 성공은 DTO 직접 반환, 오류는 기존18개 ErrorCode와 ApiError를 유지합니다. 멀티파트 최대 크기를 넘는413은 Servlet/프록시 계층의 응답일 수 있습니다. local Swagger에 banners/admin-banners 그룹이 추가됩니다.

### 이미지·실패·백업 경계

JPEG/PNG5MiB 이하, 한 변8192px 이하와2400만 화소 이하를 모두 만족해야 합니다. 긴 변2048px로 비율을 유지해 재인코딩하며 저장 결과는2MiB 이하입니다. 프로필 사진처럼 정사각형으로 자르지 않습니다. MIME/실제 형식/손상/다중 프레임을 검사하고 메타데이터·원본 파일명을 보존하지 않습니다. WebP/SVG/GIF는 지원하지 않습니다. 디코딩은 한 번에1개이며 동시 업로드는429/Retry-After로 제한합니다.

새 UUID 파일이 완성된 뒤 이미지 메타데이터·배너 포인터·문구·링크·version·감사를 하나의 DB 트랜잭션으로 바꿉니다. 확정 롤백이면 새 후보 파일만 제거하고 이전 파일은 유지합니다. 커밋 결과 불명확/프로세스 중단 시에는 참조 가능 파일을 임의 삭제하지 않습니다. 파일 누락·손상은 사용자 조회에서 비노출/404로 처리합니다.

이미지와 감사 이력은 보관 정책 확정 전 자동 물리 삭제하지 않습니다. 따라서 이미지 교체로 용량 상한에 도달하면 운영자의 참조 대조·보관 정책이 필요합니다. 업로드/변경을 일시 중지한 동일 복구 시점의 **DB와 이미지 볼륨**을 함께 백업·복원해야 하며, DB 백업만으로 이미지를 복구할 수 없습니다. 이 백업 잠금·볼륨 복구와 Private 관리자 배포 구성은 후속 OPS 작업입니다. 기능을 끄면 배너 변경 없이 노출/API 관리 접근을 중단할 수 있습니다. 적용한 V18을 수정하거나 자동 down/clean하지 않습니다.

검증 기록(2026-12-09): Windows 전체 단위 테스트321개·통합 소스 컴파일·bootJar·migrationDist 통과. Ubuntu22.04의 격리 Testcontainers MySQL8.4.13에서 V1~V18과 배너 통합8개 시나리오 통과. 실제 개발/운영 DB·관리자 계정·배포 구성은 변경하지 않았습니다.

PR #69 리뷰 보완 검증(2026-12-09): Windows 단위332개와 앱/마이그레이션 빌드, Ubuntu 격리 MySQL 인증16개·배너10개·결제수단12개(총38개)를 통과했습니다. V18 추가에 맞춰 기존 통합 테스트의 버전/적용 건수 기대값도 갱신했습니다. 테스트 관리 커넥터는 포트0에 직접 바인딩하고 실제 로컬 포트를 사용합니다. 게시 중단 visibility PATCH는 저장된 target을 유지하며 현재 외부 호스트 허용 목록으로 차단하지 않고, 재게시는 다시 검증합니다.

### 배너 배경색·소식 링크

배너 편집에서 추천 팔레트와 직접 컬러 선택으로 배경색을 지정합니다. `backgroundColor`는 엄격한 `#RRGGBB`이며 기본값은 `#fff4df`입니다. 글자는 대비에 맞춰 자동 표시하고 이미지 원본 색은 유지합니다. 앱 소식도 `target.type=external`로 링크를 지정할 수 있으며, HTTPS와 서버의 정확한 허용 호스트 검사는 광고와 동일합니다. 광고는 계속 external만 허용합니다.

BE는 V19 마이그레이션 후 실행해야 합니다. 일반 앱 시작에서는 마이그레이션하지 않습니다. 구 FE가 소식 링크를 거부하므로 새 FE 적용 전에는 소식 external을 게시하지 않습니다. 운영 DB와 배너 게시는 별도 절차로 적용합니다.


## Google 가입 프로필 수신 (BE #74)

Google 로그인은 `openid email profile`을 요청합니다. 검증된 OIDC 응답의 `name`은 신규 가입 닉네임 초기값으로 제안하고, `picture`는 허용된 Google 사진 호스트의 HTTPS만 서버에서 읽습니다. 임의 호스트·사용자정보/fragment·비표준 포트·리다이렉트·JPEG/PNG 이외·5MiB 초과·읽기 시간 초과는 거부하며 사진 없이 가입을 계속할 수 있습니다. 기존 AvatarNormalizer로256×256 JPEG 재인코딩 후 원본 URL/이미지는 별도 저장하지 않습니다.

기존 `GET /api/v1/auth/google/status`는 `signup_required`인 본인 가입 대기 세션에만 `name`, `hasPhoto`, `photoDataUrl`(자체 정규화 JPEG data URI)를 제공합니다. 다른 세션·로그인 완료·연결/재인증 결과에는 미리보기를 제공하지 않으며 `Cache-Control: no-store`를 유지합니다. 새 익명 사진 엔드포인트나 인증 matcher는 추가하지 않습니다. Google 사진 URL을 브라우저에 전달하지 않습니다.

`POST /api/v1/auth/google/signup`의 `useGooglePhoto`는 선택 boolean이며 생략 시false입니다. 사용자 확인 후true이고 수신 사진이 있을 때만 기존 user_profile_images와 avatar_version에 같은 가입 트랜잭션으로 저장합니다. 닉네임은 최종 가입 입력을 사용합니다. 기존 회원의 Google 연결/로그인은 닉네임·사진을 덮어쓰지 않으며 탈퇴 시 기존 사진 삭제 경로를 따릅니다. V20 외 추가 migration은 없습니다. Google의 name/picture 누락·실패는 가입 필수 조건이 아닙니다.


### Google ?? ?? ??

- ??? ? ??? ? ?? ?? Google ??? ??? ?? ???? ??????. ??? ??? ???/??? ?? ?? ??? ?? ?? ???, Google ?? ?? ??? ?? CONFLICT? ?????.
- ????? ?? ????? Unicode ????? ??128????. Google ??? useGooglePhoto ??? false???.
- OAuth authorization state? ?? ? ?? ID? ?????. ? ?????? ?? ??? ??? ?????, ?? ??? ?? ???? ?? ??? ?????. Google ?? ??? ? ??? ?? ???? ???, ??? ??? ?? ???? ??? ??? ????. ?? ??? ??? ??? ?? ?? ??? ?????.
- ??? ??? ??? ?????????? ??4? ???? ???? ?? ?? ? ?? ??? ???? ?? ?? ?????. ?? ???? ?? ??? ??? ??? ??? ??? ??? ???? ????. ??? ??? ??? multipart ???? ?????? ?? ??? ?????.


## 이메일 가입 완료 후 자동 로그인 (#76 / 1.10.0)

`POST /api/v1/auth/signup`의 입력과 `201 Profile` 응답 형식은 유지합니다. 이메일 인증·동의/문서 버전·만14세 이상 자기확인·닉네임/이메일 중복·비밀번호 검증을 마쳐 최종 계정 생성이 성공한 뒤, 같은 컨트롤러의 기존 `login` 경로를 `rememberMe=true`로 실행합니다(1.11.0 #78부터). 비밀번호를 다시 검증하고 사용자 버전 잠금을 확인하므로 세션 principal을 별도로 추정하지 않습니다. 이전 브라우저 유지 증명은 기존 로그인 서비스에서 정리하고 새30일 유지 증명을 발급해 신규 가입 사용자도 재진입 시 유지할 수 있습니다.

성공 시 세션 ID를 교체하고 인증 방식을 password로 기록하며 기존 CSRF를 폐기합니다. FE는 응답 Profile을 새 인증 상태로 반영하고 변경 API 전에 CSRF를 다시 취득해야 합니다. Google 가입·연결·재인증 경로는 변경하지 않으며 신규 DB migration이나 입력 필드는 없습니다.

계정 저장 트랜잭션과 이후 로그인/HTTP 세션 생성은 하나의 원자적 트랜잭션이 아닙니다. 가입 데이터가 커밋된 뒤 로그인 검증·사용자 잠금·응답 전달이 실패할 수 있습니다. 이때 서버는 가입을 자동 재시도하거나 생성 계정을 삭제하지 않습니다. FE는 `/api/v1/me`로 세션 존재 여부를 확인하고, 인증이 없으면 재가입 반복 대신 기존 이메일·비밀번호 로그인으로 복구할 수 있게 안내해야 합니다. 중복 이메일/닉네임 제약과 일회성 이메일 증명은 유지됩니다.

검증은 실제 보안 필터를 사용하는 MVC의 성공201·세션/CSRF 교체·로그인 유지 쿠키 정리·검증/고유제약 오류 시 인증 없음·가입 후 로그인 실패 복구·중복 가입 후 기존 세션 보존을 포함합니다. 실제 HTTP 쿠키 통합 테스트도 가입 직후 me200과 CSRF 재취득을 검사하도록 보완했습니다. 격리 MySQL 통합 실행과 개발/운영 적용은 별도 단계이며 자동으로 실행하지 않습니다.

## 1.11.0 앱 진입 기준 로그인 유지 (#78)

- POST /api/v1/auth/session?entry=true: 기존 본문 없음·CSRF·Profile 응답을 유지하며 유효한 로그인 유지 증명의 만료를 서버 현재 UTC+30일로 갱신합니다. 생략/false는 기존 복원 동작입니다.
- FE 최초 로드/새로고침, hidden→visible 복귀에서만 진입으로 요청합니다. 단순 focus/online·일반 업무 API·타이머는 연장하지 않습니다.
- 사용자→증명 잠금, session_version/소유/현재 validator 확인 및10초 직전 증명409 보호를 유지합니다. 쿠키가 없거나 다른 selector이면 현재 세션은 보존하되 증명을 발급/교체/갱신하지 않습니다. 실패401/409는 새 쿠키를 지우지 않습니다.
- 기존 expires_at 컬럼만 사용합니다. migration·새 의존성·JWT·Redis·주기 heartbeat를 추가하지 않습니다. DB 서버 설정이나 비밀 키를 변경하지 않습니다.
- BE를 먼저 배포한 후 FE 진입 연동을 배포합니다. 데이터베이스에 남은 유효한 증명은 서버 재시작 후에도 복원할 수 있으며, 무효·만료·폐기된 증명과 브라우저 쿠키 삭제까지 복원한다고 보장하지 않습니다.
