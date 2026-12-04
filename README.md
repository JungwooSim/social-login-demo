# social-login-demo

[TRD: 학습 - 서드파티 로그인 구현](https://big-man.atlassian.net/wiki/spaces/ME/pages/74481669)을 바탕으로 만든 Google·Apple·LINE 로그인 서버입니다.

- Kotlin 2.3, Spring Boot 3.5 (Spring MVC), Java 21
- PostgreSQL, Redis, Kafka: 이 PC의 Docker 컨테이너(`my_postgres`, `my_redis`, `my_kafka`)를 씁니다.

## 실행

```bash
# DB는 한 번만 만들면 됩니다 (이미 만들어 둠)
docker exec my_postgres psql -U big -d big_db -c "CREATE DATABASE social_login"

./gradlew bootRun          # http://localhost:8080, 테이블은 Flyway가 만든다
./gradlew test             # 테스트용 DB: social_login_test, Redis 1번 DB, Kafka test.* 토픽
```

실제 소셜 로그인 키는 `.env.example`을 `.env`로 복사해서 채웁니다. 키가 없어도 아래 가짜 로그인으로 전체 흐름을 시험할 수 있습니다.

## 키 없이 시험하기 (local 프로필 전용)

```bash
# 가입/로그인
curl -s -XPOST localhost:8080/v1/dev/login -H 'Content-Type: application/json' \
  -d '{"provider":"GOOGLE","sub":"g-1","email":"a@gmail.com","name":"홍길동","device":{"type":"PHONE","id":"phone-1"}}'

curl -s localhost:8080/v1/users/me -H "Authorization: Bearer <access_token>"
curl -s -XPOST localhost:8080/v1/auth/refresh -H 'Content-Type: application/json' -d '{"refresh_token":"<refresh_token>"}'
curl -s -XDELETE localhost:8080/v1/users/me -H "Authorization: Bearer <access_token>"
```

## API (TRD 8장)

| 하는 일 | 주소 |
|---|---|
| nonce 받기 | `POST /v1/auth/nonce` |
| 로그인 / 가입 | `POST /v1/auth/{google\|apple\|line}` |
| Android Apple 로그인 결과 받기 | `POST /v1/auth/apple/callback` |
| 로그인 연장 | `POST /v1/auth/refresh` |
| 로그아웃 | `POST /v1/auth/logout` |
| 내 정보 | `GET /v1/users/me` |
| 회원 탈퇴 | `DELETE /v1/users/me` |
| 탈퇴 취소 | `POST /v1/users/me/restore` |
| 가짜 로그인 (local 전용) | `POST /v1/dev/login` |
| 상태 확인 | `GET /health` |

## 패키지 구조

```
com.example.sociallogin
├── controller   API 입구 (Auth, User, DevLogin, Health)
├── service      업무 로직 (로그인·가입, 세션·토큰, 탈퇴, ID 토큰 확인, Apple 연동, 정리 작업)
├── repository   Spring Data JPA
├── domain       엔티티와 enum
├── dto          요청·응답, Kafka·Redis 메시지
├── event        Kafka 보내기/받기 (로그인 기록, Apple 연결 끊기)
├── config       설정 값, Bean, 인터셉터 등록
└── common       오류 응답, 인증·요청 횟수 인터셉터, 날짜 계산, 해시
```

## TRD와 다른 점

| 항목 | TRD | 여기 |
|---|---|---|
| Kafka | 없음 | 로그인 기록 저장, 탈퇴 뒤 Apple 연결 끊기(1분·10분·1시간 재시도 → DLT) |
| Redis | 쓰지 않음 | nonce·state·Apple 티켓·탈퇴 취소 토큰(TTL), JWKS 캐시(1시간), 세션 상태 캐시(1시간) |
| `auth_nonces` 테이블 | 있음 | 없음 (Redis TTL로 대신, 배치 4번도 없음) |
| `social_accounts.apple_client_id` | 없음 | 추가. Apple 연결 끊기는 토큰을 받은 client_id(번들 ID/서비스 ID)로 해야 함 |
| `version` 칸 | 없음 | 모든 테이블에 추가 (JPA 낙관적 잠금, 새 행 판별) |
| 해시 칸 형식 | `char(64)` | `varchar(64)` |
| 가짜 로그인 | 없음 | local 프로필에서만 켜짐 |

## 알아 둘 점

- `JWT_SIGNING_KEY`를 비워 두면 서버를 켤 때마다 서명 키를 새로 만듭니다. 재시작하면 기존 액세스 토큰은 무효가 되고, 앱은 리프레시로 다시 받습니다.
- Kafka가 꺼져 있으면 로그인 기록이 저장되지 않습니다 (로그인 자체는 됩니다).
- PostgreSQL 19는 Flyway가 아직 공식 지원하지 않아 경고가 나오지만 동작합니다.
