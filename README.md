# Find Theatre — Backend

공연 정보를 한 곳에서 찾고, 담고, 예매까지 연결하는 서비스의 백엔드 저장소입니다.

전국 공연 정보가 여러 사이트에 흩어져 있어 파악이 어렵다는 문제에서 출발했습니다. KOPIS Open API로 공연 데이터를 수집해 통합 제공하고, 찜한 공연을 개인 캘린더로 관리하며, 지도에서 주변 극장과 공연을 탐색할 수 있습니다.

## 주요 기능

- **공연 정보 통합 조회** — KOPIS Open API 기반 공연 데이터 수집 및 제공
- **찜 & 캘린더** — 관심 공연 저장 시 개인 캘린더에 자동 등록
- **지도 기반 탐색** — 위치 기반 반경 검색으로 주변 극장 및 공연 탐색
- **푸시 알림** — 찜한 공연의 예매 오픈 알림

## 기술 스택

| 구분      | 기술                                         |
| --------- | -------------------------------------------- |
| Language  | Java 21                                      |
| Framework | Spring Boot 4.1.x                            |
| Build     | Gradle                                       |
| Database  | PostgreSQL 18 + PostGIS                      |
| Cache     | Valkey (Redis 호환)                          |
| Auth      | JWT, OAuth2 (카카오/구글)                    |
| API Docs  | springdoc-openapi (Swagger UI)               |
| External  | KOPIS Open API, 카카오맵/네이버지도 API, FCM |

## 시작하기

### 사전 요구사항

- Java 21
- [Docker Desktop](https://www.docker.com/products/docker-desktop)

### 설치 및 실행

```bash
# 저장소 clone
git clone https://github.com/dawn-guys/find-theatre-backend.git
cd find-theatre-backend

# 환경변수 파일 생성 (Compose와 Spring Boot가 함께 읽음)
cp .env.example .env

# 로컬 DB/캐시 실행 (PostGIS, Valkey)
docker compose up -d

# 애플리케이션 실행 (local 프로필 자동 적용)
./gradlew bootRun
```

`.env`는 그대로 두어도 앱이 뜹니다. 소셜 로그인·이메일·KOPIS·지도 등 기능별 키는 팀 Notion을 참고해 채워주세요. IDE로 실행할 때는 Active profiles에 `local`을 지정합니다. 자세한 내용은 [로컬 개발 환경 설정 가이드](docs/docker/local-setup-guide.md)를 참고하세요.

### 실행 확인

- API 서버: http://localhost:8080
- Swagger UI: http://localhost:8080/swagger-ui.html

### 종료

```bash
docker compose stop      # 컨테이너 중지 (데이터 유지)
docker compose down      # 컨테이너 삭제 (데이터 유지)
```

> ⚠️ `docker compose down -v`는 DB 데이터(pgdata 볼륨)까지 완전히 삭제합니다. 데이터를 지우려는 경우에만 사용하세요.

## 프로젝트 구조

```
com.dawnguys.findtheatre
├─ performance/     # 공연
├─ theatre/         # 극장, 지도
├─ wishlist/        # 찜
├─ calendar/        # 캘린더
├─ user/            # 사용자
├─ auth/            # 인증 (JWT)
├─ external/
│  ├─ kopis/        # KOPIS 연동
│  └─ map/          # 지도 API 연동
├─ common/          # 공통 응답 포맷, 예외 처리
└─ config/          # 전역 설정
```

각 도메인 폴더는 `Controller / Service / Repository / Entity / dto`로 구성됩니다.

## 개발 규칙

### 브랜치

`main` + 기능 브랜치(GitHub Flow) 방식을 사용합니다.

```
feature/{도메인}-{작업내용}
fix/{내용}
refactor/{내용}
chore/{내용}
docs/{내용}
```

### 커밋 메시지

[Conventional Commits](https://www.conventionalcommits.org/) 형식을 따릅니다.

```
feat: 공연 찜 등록 API 구현
fix: 지도 반경 검색 좌표 오류 수정
chore: springdoc-openapi 버전 업데이트
```

### Pull Request

- PR 제목은 커밋 메시지와 동일한 형식 사용
- 최소 1인 이상 리뷰 승인 후 병합
- 병합 방식: Squash and Merge

## 트러블슈팅

| 증상                             | 해결                                                                 |
| -------------------------------- | -------------------------------------------------------------------- |
| `Connection refused`             | `docker compose up -d`로 DB 컨테이너 실행 여부 확인                  |
| `password authentication failed` | 셸에 `DB_PASSWORD` 등이 export돼 있으면 `.env`보다 우선함. [가이드](docs/docker/local-setup-guide.md#문제-해결) 참고 |
| `Could not resolve placeholder`  | `.env` 누락 또는 IDE에 `local` 프로필 미지정                         |
| Gradle 실행 오류                 | JDK 21 설치 및 적용 여부 확인                                        |

## 관련 문서

- [로컬 개발 환경 설정 가이드](docs/docker/local-setup-guide.md)
- [환경변수와 프로필](docs/docker/configuration.md)
- [실행 환경 구성 문서 모음 (로컬·개발·운영)](docs/docker/README.md)
- [KOPIS 공연 데이터 로컬 적재 가이드](docs/kopis-import-guide.md)

상세 문서는 팀 Notion에서 관리합니다.

- 요구사항 명세
- API 설계 가이드
- Docker / DB 연동 가이드
- Git 커밋·브랜치 규칙

## Contributors

[@dawn-guys](https://github.com/dawn-guys) — 곽다윗, 양덕관, 이준호, 장준영
