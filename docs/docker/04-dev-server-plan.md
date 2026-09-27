# 04. 개발 서버 배포

## 목표

팀이 함께 쓰는 개발 서버에 앱을 jar로 띄우고, DB·캐시는 같은 서버에서 Docker로 실행한다. 도메인 없이 서버 IP로 운영한다. 여기서 만든 절차를 `server-deploy-guide.md`로 정리하고 운영 서버(05)에서 재사용한다.

**전제:** 01(설정 구조), 02(Compose 기본 파일), 03(스키마 스크립트) 완료.

**변경 파일:** `docker-compose.server.yml`(신규, 서버용 override), `deploy/findtheatre.service`(신규, systemd 유닛 예시), `docs/docker/server-deploy-guide.md`(신규).

## 0. 서버 선택 (2026-09 기준, 조건은 가입 시 다시 확인)

**추천: Oracle Cloud Always Free의 Ampere A1(ARM).** 무료이고, 2026-06 이후 한도(2 OCPU / 12GB)로도 앱·PostGIS·Valkey를 한 서버에 띄우기에 충분하다. 개발 데이터는 다시 만들 수 있으므로 아래 제약을 감수할 수 있다.

- **메모리:** 한 서버에 앱·PostGIS·Valkey를 함께 띄우려면 2GB 이상이 필요하다. 무료 1GB 서버(Oracle AMD micro 등)는 부적합하다.
- **ARM 대응:** 로컬에서 쓰는 `postgis/postgis:18-3.6`은 amd64 전용이다. ARM 서버에서는 `imresamu/postgis:18-3.6`(PostGIS 공식 이미지 관리자의 다중 아키텍처 이미지, arm64는 실험 단계)을 쓴다. `docker-compose.server.yml`에서 `image`와 `platform: linux/arm64`만 바꾸면 로컬과 같은 PostgreSQL 18·PostGIS 3.6 버전과 같은 Compose 절차를 유지할 수 있다. 개발 데이터는 다시 만들 수 있으므로 실험 단계 이미지를 감수한다.
  - 이 이미지로 PostGIS 기능이 동작하지 않으면, DB만 따로 직접 설치하지 않고 아래 x86 대안으로 옮긴다. 개발 서버의 DB 절차는 Docker 하나로 유지한다(직접 설치는 운영 DB 선택지로만 05에서 다룬다).
- **유휴 회수:** 7일 동안 CPU(95번째 백분위)·네트워크·메모리 사용률이 모두 20% 미만이면 Oracle이 인스턴스를 회수할 수 있다. 계정을 사용량 기반 결제(Pay As You Go)로 전환하는 대응이 알려져 있으나 가입 시 조건을 확인한다.
- **정책 변경:** 2026-06 한도가 예고 없이 절반으로 줄었다. 무료 조건이 바뀌어도 옮길 수 있도록 서버 준비 절차를 `server-deploy-guide.md`에 재현 가능하게 남긴다.
- **대안:** 제약을 피하려면 서울 리전 저가 x86 VM(2GB 이상)을 쓴다. 이 경우 로컬과 같은 이미지를 그대로 쓴다.

참고: [Oracle Always Free Resources](https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm), [A1 한도 축소 보도(InfoQ)](https://www.infoq.com/news/2026/07/oracle-cloud-free-tier-limits/), [imresamu/postgis](https://hub.docker.com/r/imresamu/postgis)

## 1. 서버 준비

1. Java 21 런타임과 Docker(Compose 플러그인 포함)를 설치한다.
   - **시간대:** `BaseEntity`의 `createdAt`·`updatedAt`은 JVM 기본 시간대를 따른다. 클라우드 서버는 보통 UTC라 로컬과 9시간 차이로 저장된다(공연 날짜 계산은 코드에 `Asia/Seoul`로 고정돼 있어 영향 없음). systemd 유닛에 `Environment=TZ=Asia/Seoul`을 둘지 팀이 결정한다.
2. 앱 전용 OS 계정을 만든다. 앱은 root로 실행하지 않는다.
3. 방화벽은 SSH(22)와 앱 포트(8080 또는 앞단 프록시 포트)만 연다.
   - **Docker가 공개한 포트는 iptables를 직접 조작해 ufw 등 호스트 방화벽 규칙을 우회한다.** 방화벽만으로 DB·캐시 포트를 막을 수 없으므로, 02의 `127.0.0.1` 바인딩이 실제 차단 수단이다. 클라우드 보안 그룹에서도 5432·6379를 열지 않는다.
4. SSH는 키 인증만 허용하고 접근자를 필요한 사람으로 제한한다.
5. **환경 파일을 만든다.** 2절의 Compose와 3절의 앱이 모두 이 파일을 읽으므로 둘보다 먼저 준비한다.
   - 경로 `/etc/findtheatre/app.env`, 소유자 root, 그룹은 2번의 앱 계정, 권한 `640`. 홈 디렉터리나 저장소 경로에 두지 않는다.
   - 01의 변수를 모두 넣는다. `DB_HOST=localhost`, `REDIS_PASSWORD` 등 서버 값을 쓴다.
   - JWT 비밀키와 DB·Valkey 비밀번호는 로컬·운영과 다른 값을 쓴다. Compose도 읽으므로 `configuration.md`의 작성 규칙을 지키고, 비밀번호는 영문·숫자·`-`·`_`로만 만든다.
   - 원본 값은 저장소 밖(팀 비밀번호 관리 도구 등)에만 보관한다.
6. Compose 파일을 서버의 고정 경로에 둔다(예: 저장소를 `/opt/findtheatre/repo`에 clone). 이 경로에는 `.env`를 만들지 않는다.

## 2. DB·캐시 (서버 Docker)

1. 기본 `docker-compose.yml`에 `docker-compose.server.yml`을 덧씌워 쓴다.
   - 포트 바인딩(`127.0.0.1`)과 Valkey 비밀번호·healthcheck는 기본 파일(02)에 이미 있으므로 override에서 다시 정의하지 않는다. 특히 `ports`를 override에 추가하면 목록이 합쳐져 의도하지 않은 바인딩이 생길 수 있다. 바꿔야 한다면 `ports: !override`로 목록 전체를 교체한다.
   - override에는 서버에만 필요한 `restart: unless-stopped` 등을 둔다. ARM 서버라면 0번의 PostGIS 이미지 교체도 여기서 한다.
   - **Compose도 앱과 같은 환경 파일을 읽는다.** DB·Valkey 비밀번호를 두 파일에 나눠 두면 한쪽만 바꿨을 때 재시작 후 연결이 끊기므로, 1절 5번의 `/etc/findtheatre/app.env` 하나만 둔다. Compose는 `--env-file /etc/findtheatre/app.env`를 붙여 1절 6번의 경로에서 실행한다(`sudo` 사용). 서버에서 쓰는 Compose 명령은 모두 `sudo docker compose --env-file /etc/findtheatre/app.env -f docker-compose.yml -f docker-compose.server.yml ...` 형태이며(이 문서에서는 줄여서 "서버 Compose 명령"), 가이드에 이 명령을 감싼 스크립트를 둔다. `--env-file`을 빠뜨리면 필수 `DB_*` 값이 없어 실패한다.
2. 실행 전 병합 결과를 확인한다: `sudo docker compose --env-file /etc/findtheatre/app.env -f docker-compose.yml -f docker-compose.server.yml config`. 각 서비스의 `ports`에 `host_ip: 127.0.0.1` 항목만 있어야 한다. 출력에 비밀번호가 포함되므로 공유하지 않는다.
3. 실행한다: `sudo docker compose --env-file /etc/findtheatre/app.env -f docker-compose.yml -f docker-compose.server.yml up -d`.
4. 새 볼륨에 03의 `000_schema.sql`을 03의 적용 명령(`ON_ERROR_STOP`, `--single-transaction`)으로 적용한다.
5. **백업은 팀 결정 사항이다.** 공연·극장 데이터는 KOPIS 매일 동기화가 다시 채운다(빈 DB 기준 이틀쯤. 첫 서버는 로컬 Docker DB에서 복사하기로 함, `docs/kopis-daily-sync-plan.md` 후속 과제 7). 테스트 계정·찜·수작업 데이터는 복구되지 않는다.
   - 이 데이터를 모두 버려도 된다는 팀 결정이 있으면 정기 백업을 생략한다.
   - 결정 전까지는 매일 `pg_dump`를 실행해 서버 안의 별도 경로에 며칠분 보관하는 간단한 백업을 기본으로 둔다.

## 3. 앱 실행 (jar + systemd)

1. 빌드: `./gradlew bootJar`로 만든 jar를 서버의 고정 경로(예: `/opt/findtheatre/app.jar`)에 복사한다.
2. systemd 유닛:
   - `EnvironmentFile=/etc/findtheatre/app.env`(1절 5번에서 만든 파일)
   - `ExecStart=/usr/bin/java -jar /opt/findtheatre/app.jar --spring.profiles.active=dev`. 프로필은 환경 파일이 아니라 유닛에 직접 적어 누락을 막는다(01의 4번).
   - 앱 계정으로 실행, `Restart=on-failure`
   - 유닛 예시는 비밀값 없이 `deploy/`에 커밋한다.
3. 배포 절차: jar 교체 → (스키마 변경이 있으면 백업 후 번호 스크립트 적용) → `systemctl restart` → 시작 로그에서 활성 프로필과 오류 확인.
4. **비밀번호 교체 절차.** 환경 파일만 바꿔서는 교체되지 않는다.
   - DB: `POSTGRES_PASSWORD`는 볼륨을 처음 만들 때만 적용된다. 먼저 DB 안에서 `ALTER USER <계정> PASSWORD '...'`로 바꾸고, 환경 파일의 `DB_PASSWORD`를 같은 값으로 고친 뒤 앱을 재시작한다.
   - Valkey: 환경 파일의 `REDIS_PASSWORD`를 고치고 서버 Compose 명령의 `up -d`로 Valkey 컨테이너를 다시 만든 뒤 앱을 재시작한다.
   - 끝나면 새 비밀번호로 DB·Valkey에 직접 접속되는지, 앱 로그에 인증 오류가 없는지 확인한다.

## 4. 도메인 없이 운영할 때의 제약

1. `APP_CORS_ALLOWED_ORIGINS`, `APP_OAUTH2_REDIRECT_URI`는 프론트가 뜨는 주소(IP·포트) 기준으로 넣는다.
2. **구글 로그인은 개발 서버에서 테스트할 수 없다.** 구글은 localhost가 아닌 redirect URI에 IP 주소를 허용하지 않고 HTTPS를 요구한다. 개발 서버에서는 카카오 로그인만 확인하고, 구글은 도메인 확정 후 확인한다.
3. 카카오 개발자 콘솔에 `http://<서버IP>:<포트>/login/oauth2/code/kakao`를 등록할 수 있는지(IP·HTTP 허용 여부) 확인한다.
4. HTTP로만 통신하므로 개발 서버에는 실제 개인정보를 넣지 않는다.
5. 도메인이 확정되면 할 일: HTTPS 적용, 구글·카카오 콘솔에 새 redirect URI 등록, CORS·OAuth 환경변수 교체.
6. **선택지: 무료 도메인.** DuckDNS 같은 무료 서브도메인을 개발 서버에 붙이고 무료 인증서(Let's Encrypt)로 HTTPS를 적용하면, 운영 도메인이 정해지기 전에도 개발 서버에서 구글 로그인을 테스트할 수 있다. 앞단 리버스 프록시 설정이 추가로 필요하므로 도입 여부를 팀이 결정한다.

## 진행 상황

**상태: 미착수.** 01·02·03 완료 후 진행한다.

## 확인 체크리스트

- [ ] 서버의 CPU 아키텍처에 맞는 PostGIS(x86은 로컬과 같은 이미지, ARM은 0번의 대안)가 로컬과 같은 PostgreSQL 18·PostGIS 3.6 버전으로 동작한다.
- [ ] 서버 메모리가 2GB 이상이고, 앱·DB·캐시를 함께 띄운 상태에서 여유가 있다.
- [ ] 서버 시간대 처리(`TZ=Asia/Seoul` 적용 여부)가 팀 결정대로 반영됐다.
- [ ] 병합된 Compose 설정의 모든 `ports` 항목이 `host_ip: 127.0.0.1`이다.
- [ ] 서버 밖(다른 PC)에서 `<서버IP>:5432`, `<서버IP>:6379` 접속을 실제로 시도해 실패한다.
- [ ] Valkey가 인증 없는 명령을 거부하고, 두 컨테이너가 healthy다.
- [ ] 서버 재부팅 후 DB·캐시·앱이 자동으로 다시 뜬다.
- [ ] 비밀값이 `/etc/findtheatre/app.env` 한 곳에만 있고(서버 저장소 경로에 `.env` 없음), 권한이 `640`이라 관련 없는 계정은 읽을 수 없다.
- [ ] 비밀번호 교체 절차대로 DB·Valkey 비밀번호를 한 번 바꿔 보고, 재시작 후 앱이 정상 연결된다.
- [ ] 시작 로그에 활성 프로필이 `dev`로 표시되고 `ddl-auto: validate`로 시작한다.
- [ ] `http://<서버IP>:<포트>/v3/api-docs`가 응답하고, 카카오 로그인과 PostGIS 기반 검색이 동작한다.
- [ ] 개발 서버 백업 여부가 팀 결정으로 기록돼 있다.
- [ ] 저장소에 커밋된 서버 설정 파일에 비밀값이 없다.
- [ ] `server-deploy-guide.md`만 보고 다른 팀원이 배포를 재현할 수 있다.
