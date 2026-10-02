# 실행 환경 구성 문서

로컬·개발 서버·운영 서버의 실행 환경(DB·캐시·설정·비밀값)을 정리하는 문서 모음이다. 계획 문서는 상황별로, 결과 가이드는 용도별로 나눈다.

## 계획 문서

| 순서 | 문서 | 범위 | 상태 |
| --- | --- | --- | --- |
| 1 | [01-config-plan.md](01-config-plan.md) | 모든 환경이 공유하는 설정 구조와 환경변수 계약 | 완료 (#38) |
| 2 | [02-local-plan.md](02-local-plan.md) | 로컬 Docker(PostGIS·Valkey)와 팀 전환 | 완료 (#38) |
| 3 | [03-schema-plan.md](03-schema-plan.md) | 서버용 전체 스키마 스크립트 | 완료 (#45) |
| 4 | [04-dev-server-plan.md](04-dev-server-plan.md) | 개발 서버 배포 (GCP VM, 모든 구성을 컨테이너로, Caddy HTTPS) | 진행 중 |
| 5 | [05-prod-server-plan.md](05-prod-server-plan.md) | 운영 서버 배포 (DB 방식·서버 위치 미정) | 결정 대기 |

- 1은 2~5의 전제다. 2와 3은 1 이후 병행할 수 있다. 4는 1·2·3이 끝나야 하고(서버도 02의 Compose 기본 파일을 쓴다), 5는 4에서 검증한 절차를 따른다.
- 각 계획은 완료되면 역할이 끝난다. 계속 유지할 내용은 아래 가이드로 옮긴다.

## 결과 가이드 (계획 진행 중 작성)

| 문서 | 대상 | 작성하는 계획 |
| --- | --- | --- |
| [configuration.md](configuration.md) | 모두 | 01 (작성 완료) |
| [local-setup-guide.md](local-setup-guide.md) | 팀원 로컬 | 02 (기존 `docs/local-setup-guide.md`를 옮겨 다시 작성함) |
| [../sql/README.md](../sql/README.md) | 서버 DB 관리, 스키마를 바꾸는 PR 작성자 | 03 (작성 완료) |
| [server-deploy-guide.md](server-deploy-guide.md) | 개발·운영 서버 | 04 (작성 완료. 05에서 운영 차이 추가) |

개발 서버와 운영 서버는 절차가 같고 값만 다르므로 가이드를 하나로 두고 "환경별 차이" 표로 관리한다. 인프라가 달라지면(예: 운영만 관리형 DB) 해당 섹션만 나눈다.

## 확정된 결정

| 항목 | 결정 |
| --- | --- |
| 앱 실행 | 모든 서버에서 앱을 컨테이너로 실행한다(2026-09-27, 처음 결정한 jar + systemd에서 변경. 이유는 04). 개발 서버는 DB·캐시·프록시(Caddy)까지 같은 Compose로 관리하고, 이미지는 서버에서 저장소를 받아 빌드한다. 운영 DB 방식은 05에서 정한다. |
| 설정 방식 | 공통 `application.yml`의 placeholder + 환경변수. 로컬은 루트 `.env`, 서버는 환경 파일(`/etc/findtheatre/app.env`)을 Compose가 앱 컨테이너에 주입한다. |
| 서버 비밀값 | 서버의 권한 제한 환경 파일(비용 없음). 원본 값은 저장소 밖(팀 비밀번호 관리 도구 또는 권한 제한 Notion)에만 둔다. |
| 스키마 | 전체 스키마 스크립트 1개와 번호 붙인 변경 스크립트로 시작한다. 운영 배포 전에 Flyway 도입 여부를 다시 결정한다. |
| 서버 `ddl-auto` | `validate`. `update`는 local 프로필에서만 쓴다. |
| 프로필 지정 | 공통 기본값을 없앤다. 로컬은 `bootRun` 설정과 IDE 실행 구성, 서버는 `docker-compose.server.yml`에서 지정한다. |
| 포트 공개 | Compose 기본 파일부터 모든 포트를 `127.0.0.1`에만 바인딩한다. |
| Valkey 인증 | 로컬 포함 모든 환경에서 비밀번호를 켠다. |
| `application-prod.yml` | 비밀 없는 버전을 새로 작성해 커밋한다. |
| 개발 서버 | GCP e2-medium(x86, 4GB). DuckDNS `showmoa-dev.duckdns.org` + Caddy(Let's Encrypt)로 HTTPS. 외부에는 22·80·443만 연다. Compose와 앱은 같은 환경 파일 하나를 읽는다. |
| 이미지 버전 | Java 21, Spring Boot 4.1.1, `postgis/postgis:18-3.6`, `valkey/valkey:8.1.9` 유지 |

## 미정 결정

| 항목 | 선택지 | 결정할 곳 |
| --- | --- | --- |
| 운영 DB | 서버 Docker + 서버 밖 자동 백업 / 관리형 DB | 05 |
| 운영 서버 위치 | 개발 서버와 같은 GCP VM에 둘지 / 별도 VM. 04 5단계에서 잰 메모리 사용량을 보고 정한다 | 05 |
| 운영 도메인 | 우선 DuckDNS `showmoa.duckdns.org`(HTTPS는 개발 서버와 같은 Caddy 방식). 정식 도메인을 살지 결정 | 05 |
| Flyway 도입 | 운영 DB 생성 전에 결정 | 05 |
| 개발 서버 백업 생략 | 계정·찜·수작업 데이터를 버려도 되는지 팀 결정. 결정 전까지는 간단한 정기 백업 | 04 |
| 프로필 누락 시 시작 실패 검사 | 검사 코드 추가 / 시작 로그 확인으로 대신 | 01 |
| OAuth 콜백·CORS 주소 | 팀 공유값 `http://localhost:3000/oauth/callback`을 로컬 기본값으로 반영함. 프론트(Next.js, 로컬 체크아웃 `da49ba3`)에 해당 경로가 아직 없어 프론트 담당과 확정 필요 | 01 |

## 공통 원칙

- 비밀값은 저장소·문서·PR에 넣지 않는다. 문서에는 자리표시자만 적는다.
- 환경변수 이름은 `configuration.md` 한 곳에서 관리하고, `.env.example`과 서버 환경 파일은 이를 따른다.
- PR을 되돌리면 설정 파일만 되돌아간다. DB 데이터와 스키마는 되돌아가지 않으므로, 스키마를 바꾸는 작업은 적용 전에 백업한다.
