# 04. 개발 서버 배포

## 목표

팀이 함께 쓰는 개발 서버에 앱을 jar로 띄우고, DB·캐시는 같은 서버에서 Docker로 실행한다. 도메인 없이 서버 IP로 운영한다. 여기서 만든 절차를 `server-deploy-guide.md`로 정리하고 운영 서버(05)에서 재사용한다.

**전제:** 01(설정 구조), 02(Compose 기본 파일), 03(스키마 스크립트) 완료.

**변경 파일:** `docker-compose.server.yml`(신규, 서버용 override), `deploy/findtheatre.service`(신규, systemd 유닛 예시), `docs/docker/server-deploy-guide.md`(신규).

## 1. 서버 준비

1. Java 21 런타임과 Docker(Compose 플러그인 포함)를 설치한다.
2. 앱 전용 OS 계정을 만든다. 앱은 root로 실행하지 않는다.
3. 방화벽은 SSH(22)와 앱 포트(8080 또는 앞단 프록시 포트)만 연다.
   - **Docker가 공개한 포트는 iptables를 직접 조작해 ufw 등 호스트 방화벽 규칙을 우회한다.** 방화벽만으로 DB·캐시 포트를 막을 수 없으므로, 02의 `127.0.0.1` 바인딩이 실제 차단 수단이다. 클라우드 보안 그룹에서도 5432·6379를 열지 않는다.
4. SSH는 키 인증만 허용하고 접근자를 필요한 사람으로 제한한다.

## 2. DB·캐시 (서버 Docker)

1. 기본 `docker-compose.yml`에 `docker-compose.server.yml`을 덧씌워 실행한다: `docker compose -f docker-compose.yml -f docker-compose.server.yml up -d`.
   - 포트 바인딩(`127.0.0.1`)과 Valkey 비밀번호·healthcheck는 기본 파일(02)에 이미 있으므로 override에서 다시 정의하지 않는다. 특히 `ports`를 override에 추가하면 목록이 합쳐져 의도하지 않은 바인딩이 생길 수 있다. 바꿔야 한다면 `ports: !override`로 목록 전체를 교체한다.
   - override에는 서버에만 필요한 `restart: unless-stopped` 등을 둔다.
   - Compose가 읽을 변수(`DB_*`, `REDIS_PASSWORD`)는 서버의 Compose 전용 `.env`(권한 `600`)에 둔다. 앱 환경 파일과 값은 같게 유지한다.
2. 실행 전 `docker compose -f docker-compose.yml -f docker-compose.server.yml config`로 병합 결과를 확인한다. 각 서비스의 `ports`에 `host_ip: 127.0.0.1` 항목만 있어야 한다. 출력에 비밀번호가 포함되므로 공유하지 않는다.
3. 새 볼륨에 03의 `000_schema.sql`을 적용한다.
4. **백업은 팀 결정 사항이다.** KOPIS 재적재로 복구되는 것은 공연·극장 데이터뿐이고, 적재 기간도 코드에 2026-09-15~10-15로 고정돼 있다. 테스트 계정·찜·수작업 데이터는 복구되지 않는다.
   - 이 데이터를 모두 버려도 된다는 팀 결정이 있으면 정기 백업을 생략한다.
   - 결정 전까지는 매일 `pg_dump`를 실행해 서버 안의 별도 경로에 며칠분 보관하는 간단한 백업을 기본으로 둔다.

## 3. 앱 실행 (jar + systemd)

1. 빌드: `./gradlew bootJar`로 만든 jar를 서버의 고정 경로(예: `/opt/findtheatre/app.jar`)에 복사한다.
2. 환경 파일: `/etc/findtheatre/app.env`에 01의 변수를 둔다.
   - 소유자 root, 그룹은 앱 계정, 권한 `640`. 홈 디렉터리나 저장소 경로에 두지 않는다.
   - `DB_HOST=localhost`, `REDIS_PASSWORD` 등 서버 값을 넣는다.
   - JWT 비밀키와 DB·Valkey 비밀번호는 로컬·운영과 다른 값을 쓴다.
   - 원본 값은 저장소 밖(팀 비밀번호 관리 도구 등)에만 보관한다.
3. systemd 유닛:
   - `EnvironmentFile=/etc/findtheatre/app.env`
   - `ExecStart=/usr/bin/java -jar /opt/findtheatre/app.jar --spring.profiles.active=dev`. 프로필은 환경 파일이 아니라 유닛에 직접 적어 누락을 막는다(01의 4번).
   - 앱 계정으로 실행, `Restart=on-failure`
   - 유닛 예시는 비밀값 없이 `deploy/`에 커밋한다.
4. 배포 절차: jar 교체 → (스키마 변경이 있으면 백업 후 번호 스크립트 적용) → `systemctl restart` → 시작 로그에서 활성 프로필과 오류 확인.

## 4. 도메인 없이 운영할 때의 제약

1. `APP_CORS_ALLOWED_ORIGINS`, `APP_OAUTH2_REDIRECT_URI`는 프론트가 뜨는 주소(IP·포트) 기준으로 넣는다.
2. **구글 로그인은 개발 서버에서 테스트할 수 없다.** 구글은 localhost가 아닌 redirect URI에 IP 주소를 허용하지 않고 HTTPS를 요구한다. 개발 서버에서는 카카오 로그인만 확인하고, 구글은 도메인 확정 후 확인한다.
3. 카카오 개발자 콘솔에 `http://<서버IP>:<포트>/login/oauth2/code/kakao`를 등록할 수 있는지(IP·HTTP 허용 여부) 확인한다.
4. HTTP로만 통신하므로 개발 서버에는 실제 개인정보를 넣지 않는다.
5. 도메인이 확정되면 할 일: HTTPS 적용, 구글·카카오 콘솔에 새 redirect URI 등록, CORS·OAuth 환경변수 교체.

## 진행 상황

**상태: 미착수.** 01·02·03 완료 후 진행한다.

## 확인 체크리스트

- [ ] 병합된 Compose 설정의 모든 `ports` 항목이 `host_ip: 127.0.0.1`이다.
- [ ] 서버 밖(다른 PC)에서 `<서버IP>:5432`, `<서버IP>:6379` 접속을 실제로 시도해 실패한다.
- [ ] Valkey가 인증 없는 명령을 거부하고, 두 컨테이너가 healthy다.
- [ ] 서버 재부팅 후 DB·캐시·앱이 자동으로 다시 뜬다.
- [ ] 앱 환경 파일 권한이 `640`, Compose `.env` 권한이 `600`이고 관련 없는 계정은 읽을 수 없다.
- [ ] 시작 로그에 활성 프로필이 `dev`로 표시되고 `ddl-auto: validate`로 시작한다.
- [ ] `http://<서버IP>:<포트>/v3/api-docs`가 응답하고, 카카오 로그인과 PostGIS 기반 검색이 동작한다.
- [ ] 개발 서버 백업 여부가 팀 결정으로 기록돼 있다.
- [ ] 저장소에 커밋된 서버 설정 파일에 비밀값이 없다.
- [ ] `server-deploy-guide.md`만 보고 다른 팀원이 배포를 재현할 수 있다.
