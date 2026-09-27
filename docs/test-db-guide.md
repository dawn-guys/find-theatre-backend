# 테스트 DB 가이드

`./gradlew build`(또는 `./gradlew test`)의 테스트 중 일부는 실제 PostgreSQL에 붙습니다(`@SpringBootTest`). 이 테스트들이 **개발 DB를 건드리지 않도록** 테스트 전용 DB와 테스트 전용 계정만 쓰게 되어 있습니다. 처음 한 번 준비 스크립트를 실행해야 테스트가 통과합니다.

## 처음 한 번: 테스트 DB 준비

평소 쓰는 PostgreSQL(개발 DB가 있는 곳)에 테스트 전용 계정 `findtheatre_test`와, 그 계정이 소유한 DB `findtheatre_test`를 만듭니다. PostGIS 확장이 있는 이미지면 확장도 만듭니다.

**Docker Compose로 띄운 경우** (저장소의 `docker-compose.yml`)

```bash
docker compose up -d
docker compose exec -T postgres psql -v ON_ERROR_STOP=1 -U findtheatre -d postgres -f - < scripts/local-test-db-setup.sql
```

**PostgreSQL을 직접 설치한 경우** (관리자 계정으로 실행)

```bash
psql -v ON_ERROR_STOP=1 -h localhost -p 5432 -U <관리자 계정> -d postgres -f scripts/local-test-db-setup.sql
```

끝에 `테스트 DB 준비 완료: DB=findtheatre_test 계정=findtheatre_test`가 나오면 됩니다. 그다음 `./gradlew build`를 실행하세요.

- **기존 볼륨을 지울 필요가 없습니다.** Docker 이미지의 초기화 스크립트는 빈 볼륨에서만 실행되므로, 이미 쓰던 볼륨에도 적용되도록 스크립트를 직접 실행하는 방식입니다.
- **여러 번 실행해도 안전합니다.** 이미 있는 계정·DB는 검증만 하고 다시 만들지 않습니다. 기존 계정의 비밀번호도 바꾸지 않습니다.
- **기존 계정·DB가 기대와 다르면 아무것도 바꾸지 않고 멈춥니다.** 같은 이름의 계정이 superuser이거나, 다른 역할의 멤버이거나, DB 소유자가 다른 경우입니다. 스크립트가 자동으로 고치지 않으니, 오류 메시지를 보고 직접 정리한 뒤 다시 실행하세요.
- `CREATE DATABASE`는 트랜잭션 안에서 실행할 수 없어서 `--single-transaction`은 쓰지 않습니다.

## 어떻게 보호되나 (두 겹)

1. **실제 보호: 계정 권한.** 테스트는 `findtheatre_test` 계정으로만 접속합니다. 이 계정은 superuser가 아니고 개발 DB의 테이블에 권한이 없습니다. 그래서 설정을 잘못해 개발 DB를 가리켜도 테이블을 만들거나 지우거나 고칠 수 없습니다.
2. **보조 장치: DB 이름 확인.** 테스트가 시작될 때 접속할 DB 이름이 `_test`로 끝나지 않으면, DB에 접속하기 전에 바로 실패합니다(`TestDatabaseGuard`).

테스트 DB는 `ddl-auto: create-drop`이라 테스트가 시작할 때 테이블을 만들고 끝날 때 지웁니다. 지켜야 할 데이터가 없는 DB입니다.

## 설정 (`src/test/resources/application-test.yml`)

모든 테스트는 `local,test` 프로필로 실행됩니다. `build.gradle`의 `test` 태스크가 지정하고, DB에 붙는 테스트 클래스에도 `@ActiveProfiles({"local", "test"})`가 붙어 있습니다. `test` 프로필은 `.env`의 개발 DB 이름·계정(`DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`)을 쓰지 않고, 아래 값을 씁니다.

| 환경변수 | 기본값 | 설명 |
| --- | --- | --- |
| `DB_HOST` | `localhost` | 개발 DB와 같은 PostgreSQL. `.env` 값을 그대로 씁니다 |
| `DB_PORT` | `5432` | 개발 DB와 같은 PostgreSQL. `.env` 값을 그대로 씁니다 |
| `TEST_DB_NAME` | `findtheatre_test` | 반드시 `_test`로 끝나야 합니다 |
| `TEST_DB_USERNAME` | `findtheatre_test` | 테스트 전용 계정 |
| `TEST_DB_PASSWORD` | `findtheatre_test` | 로컬 전용 계정이라 기본 비밀번호를 둡니다(서버에는 만들지 않습니다) |

호스트·포트는 `.env`를 따르므로 따로 줄 필요가 없습니다. `TEST_DB_*`를 바꿔 쓰려면 `.env`에 넣거나 실행할 때 환경변수로 넘기세요.

`test` 프로필은 `local` 프로필 위에 DB 설정만 덮어씁니다. DB 외의 설정(JWT, 소셜 로그인, 메일, KOPIS 등)은 `.env`와 `local` 프로필 기본값을 그대로 씁니다. 그래서 [로컬 개발 환경 설정 가이드](docker/local-setup-guide.md)대로 `.env`를 만들어 두면 추가 설정 없이 `./gradlew build`가 통과합니다. 테스트는 KOPIS·메일을 실제로 호출하지 않으므로 그 값이 비어 있어도 됩니다.

## 새 테스트를 만들 때

- DB에 붙는 테스트(`@SpringBootTest` 등)에는 `@ActiveProfiles({"local", "test"})`를 붙이세요. Gradle은 프로필을 자동으로 지정하지만, IDE에서 테스트를 바로 실행할 때를 위해 필요합니다.
- 개발 DB 계정이나 개발 DB 주소를 테스트 설정에 넣지 마세요.
- 이름·비밀번호를 바꾸고 싶으면 준비 스크립트에 `-v test_user=... -v test_db=... -v test_password=...`를 붙이고, 같은 값을 위 환경변수로 넘기세요.

## 같은 PostgreSQL을 여러 사람이 쓴다면

`create-drop`이 서로의 테스트를 망가뜨리지 않도록 사람마다 테스트 DB 이름을 나누세요. 예: `-v test_db=findtheatre_<이름>_test`로 준비하고 `TEST_DB_NAME=findtheatre_<이름>_test`로 실행합니다. 각자 자기 PostgreSQL을 쓰면 해당 없습니다.

## 문제 해결

| 증상 | 원인 / 해결 |
| --- | --- |
| 테스트가 `role "findtheatre_test" does not exist`, `password authentication failed for user "findtheatre_test"`, `database "findtheatre_test" does not exist` 중 하나로 실패 | 테스트 DB를 아직 준비하지 않았습니다. 위 "처음 한 번" 명령을 실행하세요. |
| `Connection refused` | PostgreSQL이 꺼져 있거나 포트가 다릅니다. `docker compose up -d` 또는 `.env`의 `DB_PORT` 확인. |
| `Could not resolve placeholder 'JWT_SECRET'` 등 | `.env`가 없거나 항목이 빠졌습니다. [로컬 개발 환경 설정 가이드](docker/local-setup-guide.md)대로 `.env.example`을 복사해 만드세요. |
| `테스트 DB 이름은 '_test'로 끝나야 합니다` | `TEST_DB_NAME`이 `_test`로 끝나지 않습니다. 개발 DB를 보호하려고 테스트를 멈춘 것입니다. |
| 준비 스크립트가 `기존 계정 ...에 불필요한 권한이 있습니다` 등으로 멈춤 | 같은 이름의 계정·DB가 기대와 다른 권한으로 이미 있습니다. 메시지대로 직접 확인·정리한 뒤 다시 실행하세요. 스크립트는 아무것도 바꾸지 않았습니다. |
| 준비 스크립트가 `관리자(superuser) 계정으로 실행해야 합니다`로 멈춤 | 관리자 계정으로 실행하세요. Docker Compose라면 `.env`의 `DB_USERNAME`(기본 `findtheatre`)입니다. |

## 참고

- CI에서의 테스트 DB 구성은 아직 정하지 않았습니다(CI 도입 시 따로 결정).
