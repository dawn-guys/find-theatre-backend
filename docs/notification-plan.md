# 찜한 공연 알림 (알림함 + FCM 웹 푸시)

## 한눈에
- 끝나면: 찜한 공연이 내일 시작하거나 3일 뒤 끝나면, 매일 오전 10시(KST)에 알림함에 알림이 쌓이고 등록된 브라우저로 웹 푸시가 간다.
- 결정 필요: 없음
- 프론트 공유: 아래 `프론트와 맞출 것`을 프론트 담당자에게 전달한다
- 규모: 코드 4단계 + dev 서버 적용(사람이 할 일)

## 프론트와 맞출 것
프론트(`dawn-guys/find-theatre-frontend`)에는 알림함 화면(`/notification`)과 헤더 종 아이콘이 목 데이터로만 있고, 웹 푸시 코드는 없다(2026-12-19 `origin/main` 기준).

- **예매 오픈 알림은 이번에 없다.** 예매 오픈일 데이터 출처가 없다. 알림은 찜한 공연의 "내일 시작"과 "3일 뒤 종료" 두 종류다. 목 데이터의 "예매 오픈이 하루 남았습니다" 문구는 실제로 오지 않는다.
- **알림 목록 응답** `GET /api/notifications`: 최근 90일 알림을 최신순으로 한 번에 준다(최대 200개, 페이지네이션 없음).
  - 항목: `id`(number), `type`(`START_REMINDER` | `END_REMINDER`), `performanceId`(number), `performanceName`, `message`, `read`, `createdAt`(KST 오프셋을 붙인 시각, 예: `2026-12-20T10:00:00+09:00`. 찜 API의 `wishedAt`과 같은 방식)
  - 화면의 `highlight`는 `performanceName`, `body`는 `message`에 해당한다. `message`는 공연명 뒤에 붙는 문구다(예: `공연이 내일 시작해요.`).
- **안 읽은 개수** `GET /api/notifications/unread-count` → `{"count": 2}`. 헤더 종 아이콘의 점에 쓴다. 목록과 같이 최근 90일 안의 알림만 센다.
- **읽음 처리 시점은 프론트가 정한다.** 하나 읽음 `PATCH /api/notifications/{id}/read`과 전체 읽음 `PATCH /api/notifications/read-all`을 둘 다 제공한다. 행을 클릭할 때 하나 읽음을 부를지, 알림함에 들어올 때 전체 읽음을 부를지 정해서 알려 달라.
- **알림 설정** `GET`/`PUT /api/notification-settings` `{"startReminder": true, "endReminder": true}`. 설정 화면을 만들지는 프론트가 정한다.
- **웹 푸시를 위해 프론트가 할 일**
  1. Firebase JS SDK를 추가하고 `firebaseConfig`와 VAPID 공개 키를 넣는다. 두 값은 Firebase 프로젝트를 만든 뒤 백엔드가 전달한다.
  2. `firebase-messaging-sw.js` 서비스 워커를 등록한다.
  3. 로그인 사용자가 동의하면 알림 권한을 요청하고 `getToken()`으로 토큰을 받는다.
  4. 토큰을 `PUT /api/device-tokens` `{"token": "..."}`로 등록한다. **로그인할 때마다 반드시 다시 등록한다**(이메일·소셜 로그인 모두). 토큰 값이 전과 같아도 해야 한다. 서버는 마지막 로그인·로그아웃보다 먼저 등록된 토큰을 끊긴 기기로 보고 보내지 않는다. **로그인한 상태로 사이트를 열 때마다도 반드시 다시 등록한다**(upsert). 14일 동안 다시 등록되지 않은 토큰은 서버가 지우므로, 빠뜨리면 계속 쓰는 사용자도 푸시가 끊긴다. 액세스 토큰 재발급(`/api/auth/refresh`)은 로그인으로 치지 않는다.
  5. 로그아웃할 때 `DELETE /api/device-tokens` `{"token": "..."}`(본문)로 지운다. **로그아웃 API보다 먼저** 부른다. 로그아웃 뒤에는 인증이 없어 401로 실패한다. 실패해도 서버가 발송 직전에 걸러 그 브라우저로는 보내지 않는다(S16-1).
  6. 사이트가 열려 있을 때 오는 메시지(`onMessage`)를 토스트로 보여줄지 정한다.
- **푸시 내용**: 제목은 공연명, 본문은 `message`다. 데이터에 `type`, `performanceId`, `notificationId`가 있다. 알림을 누르면 `{프론트 주소}/detail/{performanceId}`가 열린다.
- iPhone은 홈 화면에 추가한 PWA에서만 웹 푸시를 받는다.

## 1. 알림함 조회 (R1)
로그인 사용자는 자기 알림 목록을 최신순으로 한 번에 조회하고(최대 200개), 안 읽은 개수를 조회한다.

S1 정상: 내 알림만 최신순 [테스트]
- Given 사용자 A의 알림 3개(생성 시각 1일 전, 3일 전, 2일 전 순으로 저장)와 사용자 B의 알림 1개
- When  A가 `GET /api/notifications`
- Then  1일 전, 2일 전, 3일 전 순서로 3개가 온다
- Then  각 항목에 `id`, `type`, `performanceId`, `performanceName`, `message`, `read`, `createdAt`이 있다
- Then  B의 알림은 없다

S2 정상: 안 읽은 개수 [테스트]
- Given A의 알림 3개 중 1개가 읽음 상태
- When  A가 `GET /api/notifications/unread-count`
- Then  `{"count": 2}`

S2-1 경계: 90일 지난 알림은 세지 않음 [테스트]
- Given A의 안 읽은 알림이 90일 1초 전, 정확히 90일 전, 지금 하나씩
- When  A가 `GET /api/notifications/unread-count`
- Then  `{"count": 2}` (목록에 보이는 알림과 같다)

S3 실패: 미인증 [테스트]
- Given 토큰 없이
- When  `GET /api/notifications`
- Then  401

## 2. 읽음 처리 (R2)
사용자는 알림 하나 또는 자기 알림 전체를 읽음 처리한다.

S4 정상: 하나 읽음 [테스트]
- Given A의 안 읽은 알림 1개
- When  A가 `PATCH /api/notifications/{id}/read`
- Then  204이고 그 알림의 `read`가 true, 안 읽은 개수가 1 줄어든다

S5 실패: 남의 알림 [테스트]
- Given B의 알림 1개
- When  A가 그 id로 `PATCH /api/notifications/{id}/read`
- Then  404 `NOTIFICATION_NOT_FOUND`이고 B의 알림은 안 읽은 상태 그대로다

S6 정상: 전체 읽음 [테스트]
- Given A의 안 읽은 알림 3개, B의 안 읽은 알림 1개
- When  A가 `PATCH /api/notifications/read-all`
- Then  A의 안 읽은 개수는 0, B의 안 읽은 개수는 1

## 3. 알림 설정 (R3)
사용자는 시작 알림과 종료 임박 알림을 종류별로 켜고 끈다. 설정한 적이 없으면 둘 다 켜져 있다.

S7 정상: 기본값 [테스트]
- Given 설정 행이 없는 사용자 A
- When  A가 `GET /api/notification-settings`
- Then  `{"startReminder": true, "endReminder": true}`

S8 정상: 변경 [테스트]
- When  A가 `PUT /api/notification-settings` `{"startReminder": false, "endReminder": true}`
- Then  204이고 다시 조회하면 `startReminder`가 false

## 4. 시작 알림 생성 (R4)
매일 오전 10시(KST)에 찜한 공연 중 시작일이 내일인 공연마다 `START_REMINDER` 알림을 만든다.

S9 정상 [테스트]
- Given 오늘은 2026-12-20(KST)
- Given A가 시작일 2026-12-21인 공연 X를 찜함
- Given A가 시작일 2026-12-22인 공연 Y를 찜함
- When  알림 생성 실행
- Then  A에게 X에 대한 알림 1개만 생긴다
- Then  `performanceName`은 `X`, `message`는 `공연이 내일 시작해요.`

S10 정상: 설정을 끈 사용자 (R4·R5·R3) [테스트]
- Given 오늘은 2026-12-20
- Given A는 `startReminder` false, `endReminder` true이고, B는 `startReminder` true, `endReminder` false
- Given A와 B 모두 시작일 2026-12-21인 공연 X와 종료일 2026-12-23인 공연 Z를 찜함
- When  알림 생성 실행
- Then  A에게는 Z 종료 알림만, B에게는 X 시작 알림만 생긴다

## 5. 종료 임박 알림 생성 (R5)
같은 실행에서 찜한 공연 중 종료일이 3일 뒤인 공연마다 `END_REMINDER` 알림을 만든다. 오픈런 공연은 제외한다.

S11 정상 [테스트]
- Given 오늘은 2026-12-20, A가 종료일 2026-12-23인 공연 Z를 찜함
- When  알림 생성 실행
- Then  A에게 Z에 대한 알림 1개가 생긴다
- Then  `performanceName`은 `Z`, `message`는 `공연이 12월 23일에 끝나요.`

S12 경계: 오픈런 제외 [테스트]
- Given A가 종료일 2026-12-23이고 `openRun`이 true인 공연을 찜함
- When  알림 생성 실행
- Then  알림이 생기지 않는다

S12-1 경계: 아직 시작하지 않은 짧은 공연 [테스트]
- Given 오늘은 2026-12-20(KST), A가 2026-12-23 하루 공연 W(시작일 12-23)와 시작일 2026-12-20·종료일 2026-12-23인 공연 V, 시작일이 비어 있고 종료일 2026-12-23인 공연 U를 찜함
- When  알림 생성 실행
- Then  W의 종료 알림은 생기지 않는다(시작 전 공연은 시작 알림이 대신한다. 시작 알림은 12-22에 간다)
- Then  V와 U의 종료 알림은 생긴다(시작일이 오늘이거나 비어 있으면 보낸다)
- Then  그래서 시작일이 "종료일 − 3일"보다 늦은 짧은 공연은 시작 알림만 받는다(PR #81 리뷰)

## 6. 중복 방지 (R6)
같은 사용자·공연·종류·대상 날짜(시작 알림은 시작일, 종료 알림은 종료일)의 알림은 한 번만 만든다. 공연 날짜가 바뀌면 새 날짜로 다시 만든다.

S13 경계: 두 번 실행 [테스트]
- Given S9의 상황에서 알림 생성을 한 번 실행함
- When  같은 날 알림 생성을 한 번 더 실행
- Then  A의 X 시작 알림은 여전히 1개이고 두 번째 실행은 오류 없이 끝난다
- Then  두 번째 실행이 발송 담당에 넘긴 새 알림 id는 0개다

S13-1 경계: 공연 날짜 변경 [테스트]
- Given 2026-12-20에 종료일 2026-12-23인 공연 Z의 종료 알림이 A에게 생김
- Given Z의 종료일이 2027-01-31로 바뀜
- When  2027-01-28에 알림 생성 실행, 같은 날 한 번 더 실행
- Then  A에게 `공연이 1월 31일에 끝나요.` 종료 알림이 새로 생겨 Z 종료 알림이 2개다
- Then  두 번째 실행이 넘긴 새 알림 id는 1개, 같은 날 다시 실행하면 0개다

S13-2 경계: 10시 실행을 놓친 뒤 앱 시작 [테스트]
- Given dev·prod 프로필, 10:00에 앱이 내려가 있어 그날 알림 생성이 실행되지 않음
- When  같은 날 10:00~21:59 사이에 앱이 다 뜸(`ApplicationReadyEvent`)
- Then  알림 생성이 스케줄러 스레드에서 한 번 실행되어 그날 알림이 생긴다
- Then  10:00 이전이나 22:00 이후에 뜨면 실행하지 않는다(밤에 "내일 시작" 푸시를 보내지 않기 위해. 10:00 이전이면 그날 cron이 돈다)
- Then  이미 10:00 실행이 끝난 날 다시 떠도 새 알림은 0개다(S13의 유니크 키)
- Then  알림 생성은 언제 돌든 그날 10:00(KST) 전에 만든 찜만 대상으로 한다. 그래서 15:00에 다시 떠도 10:00~15:00에 새로 찜한 공연의 알림은 생기지 않고, 보충 실행 결과가 10시 실행과 같다(PR #81 리뷰)

## 7. 기기 토큰 등록·삭제 (R7)
로그인 사용자는 브라우저의 FCM 토큰을 등록하고 삭제한다. 한 사용자가 여러 토큰을 가질 수 있다.

S14 정상: 등록 [테스트]
- When  A가 `PUT /api/device-tokens` `{"token": "tok-1"}`를 두 번
- Then  두 번 다 204이고 `device_tokens`에 `tok-1` 행이 1개, 마지막 등록 시각이 두 번째 요청 시각이다

S14-1 경계: 토큰 수 제한 [테스트]
- Given A의 토큰 10개(마지막 등록 시각이 모두 다름)
- When  A가 새 토큰 `tok-11` 등록
- Then  204이고 A의 토큰은 10개, 마지막 등록 시각이 가장 오래된 토큰이 지워지고 `tok-11`이 있다

S15 경계: 다른 사용자가 같은 토큰 등록 [테스트]
- Given `tok-1`이 A의 토큰으로 등록됨 (같은 브라우저에서 A가 로그아웃 처리 없이 떠남)
- When  B가 `PUT /api/device-tokens` `{"token": "tok-1"}`
- Then  `tok-1`의 소유자가 B로 바뀐다
- Then  이후 A의 알림은 `tok-1`로 발송되지 않는다

S16 정상: 삭제 [테스트]
- Given A의 토큰 `tok-1`, B의 토큰 `tok-2`
- When  A가 `DELETE /api/device-tokens` `{"token": "tok-1"}`, 이어서 `{"token": "tok-2"}`
- Then  두 번 다 204이고 `tok-1`은 지워지고 `tok-2`는 남는다

S16-1 경계: 로그인이 끊긴 기기 [테스트]
- Given A가 PC방에서 `tok-old`를 등록한 뒤 집에서 다시 로그인하고 `tok-new`를 등록함
- When  알림 발송
- Then  `tok-new`로만 보내고 `tok-old`는 지운다. 마지막 로그인·로그아웃 시각은 `AuthService.isTokenIssuedBeforeLastLogin`으로 확인하므로 로그아웃, 비밀번호 변경·재설정, 소셜 로그인도 같다
- Then  확인과 삭제 사이에 같은 토큰이 다시 등록되면 지우지 않는다
- Then  토큰과 로그인 상태는 묶음이 아니라 알림마다 보내기 직전에 확인한다. 발송이 도는 동안 앞 순서의 알림을 보낸 뒤 로그아웃하거나 토큰 소유자가 바뀐 기기에는 뒤 순서의 알림이 가지 않는다

S16-2 정상: 끊긴 기기 토큰의 매일 정리 [테스트]
- Given 마지막 로그인보다 먼저 등록된 `tok-old`와 나중에 등록된 `tok-new`
- When  03:30 정리 실행
- Then  `tok-old`만 지워진다. 마지막 로그인 기록은 Redis에 14일만 남으므로, 그날 알림이 없는 사용자의 토큰도 그 전에 치운다

S16-3 실패: Redis 장애 [테스트]
- Given 마지막 로그인 시각을 조회할 수 없음
- When  알림 발송, 정리 실행
- Then  끊긴 기기인지 알 수 없으므로 푸시를 보내지 않고 토큰도 지우지 않는다. 알림함 알림은 남고, ERROR 로그가 남으며, 오래된 알림과 14일 지난 토큰 정리는 그대로 된다
- Then  발송에서 조회 실패는 S19-2의 연속 실패로 센다. 알림마다 Redis 시간 제한을 기다리며 예약 작업 스레드를 붙잡지 않기 위해서다

S16-4 경계: DB 복원과 Valkey 비밀번호 교체 [명령]
- Given 백업에 지금은 끊긴 기기의 토큰이 들어 있음
- When  `deploy/restore-db.sh`로 복원하거나(중간에 `--abort`로 되돌리는 경우 포함) `deploy/rotate-password.sh redis`를 실행
- Then  외부 연결을 열기 전에 `device_tokens`가 비워진다. Valkey의 마지막 로그인 기록이 사라져 끊긴 기기를 가려낼 수 없기 때문이다. 모두 다시 로그인하면서 토큰도 다시 등록된다
- Then  `device_tokens`가 없는 옛 백업도 오류 없이 복원된다

## 8. 웹 푸시 발송 (R8)
알림 생성 실행이 새로 만든 알림마다 그 사용자의 모든 토큰으로 FCM 웹 푸시를 보낸다.

S17 정상 [테스트]
- Given S9의 상황에서 A의 토큰 `tok-1`, `tok-2`
- When  알림 생성 실행
- Then  발송기가 받은 요청은 토큰 2개, 제목 `X`, 본문 `공연이 내일 시작해요.`, 데이터 `type=START_REMINDER`, `performanceId=X의 id`, `notificationId`
- Then  클릭 주소는 `{app.front-base-url}/detail/{X의 id}`

S17-1 경계: 지난 알림은 늦게 도착하지 않음 [테스트]
- Given 2026-12-20 10:00(KST)에 생긴 X 시작 알림(대상 날짜 12-21)과 Z 종료 알림(대상 날짜 12-23)
- When  발송
- Then  시작 알림 요청의 보관 시간(TTL)은 12-21 00:00까지인 50400초, 종료 알림은 12-24 00:00까지인 309600초다
- Then  FCM 요청의 웹 푸시 헤더 `TTL`에 그 초가 들어간다. 꺼져 있던 브라우저가 그 뒤에 켜지면 FCM이 버린다(기본 보관 4주를 쓰지 않는다)

S18 실패: 무효 토큰 정리 [테스트]
- Given A의 토큰 `tok-1`(정상), `tok-dead`, `tok-bad`
- Given 발송기가 `tok-dead`에 `UNREGISTERED`, `tok-bad`에 `INVALID_ARGUMENT`를 돌려줌
- When  알림 생성 실행
- Then  `tok-dead`만 지워지고 `tok-1`, `tok-bad`는 남는다
- Then  `tok-bad`의 오류가 WARN 로그에 남는다

S19 실패: 발송 예외 [테스트]
- Given A와 B가 각각 토큰 1개를 갖고 공연 X를 찜함
- Given 발송기가 A의 발송에서 예외를 던지고(FCM 장애) B의 발송은 성공함
- When  알림 생성 실행
- Then  A와 B의 알림함 알림이 모두 남는다
- Then  B의 발송 요청이 발송기에 도착하고, 실행은 오류 없이 끝나며, A의 실패가 ERROR 로그에 남는다

S19-1 실패: FCM 응답 없음 [테스트]
- Given 키가 있는 환경
- When  `FirebaseOptions`를 만든다
- Then  연결 10초, 읽기 30초, 쓰기 30초 제한이 들어 있다. firebase-admin 9.12.0의 기본값 0은 무제한 대기라, 응답이 멈추면 예약 작업 스레드(하나)가 막혀 KOPIS 동기화와 정리 작업까지 서기 때문이다

S19-2 실패: FCM 장애가 이어짐 [테스트]
- Given 새 알림 5개, FCM이 모든 요청에서 장애(UNAVAILABLE, 시간 초과)나 권한 오류(403)를 돌려줌
- Given firebase-admin의 `sendEachForMulticast`는 이런 오류를 예외가 아니라 토큰별 실패 응답으로 돌려준다(실제 키로 확인). 그래서 발송기는 모든 응답이 토큰 자체의 오류(`UNREGISTERED`, `INVALID_ARGUMENT`, `SENDER_ID_MISMATCH`)가 아닌 실패이면 예외로 바꾼다
- When  발송
- Then  발송기 호출은 3번에서 멈추고, 남은 알림은 그 회차에 보내지 않는다. 멈춘 사실과 남은 건수가 ERROR 로그 한 줄로 남는다
- Then  알림함의 알림 5개는 모두 남고 실행은 오류 없이 끝난다
- Then  중간에 성공이 끼면 연속 실패 수는 0으로 돌아간다. 토큰별 오류(`UNREGISTERED` 등)는 장애로 세지 않는다

S20 정상: 토큰 없는 사용자 [테스트]
- Given A의 토큰이 없음
- When  알림 생성 실행
- Then  알림함에 알림이 생기고 발송 요청은 없다

## 9. 키가 없는 환경 (R9)
Firebase 키 경로가 설정되지 않으면 실제로 보내지 않고 로그만 남기는 발송기를 쓴다.

S21 정상 [명령]
- Given `FIREBASE_CREDENTIALS_PATH`가 없는 로컬 환경
- When  `./gradlew bootRun`
- Then  앱이 정상 기동하고 시작 로그에 "FCM 비활성(로그 발송기)" 한 줄이 남는다

S22 정상: 키가 있으면 실제 발송기 [명령]
- Given 존재하는 서비스 계정 JSON 경로를 `FIREBASE_CREDENTIALS_PATH`로 지정
- When  앱 기동
- Then  시작 로그에 FCM 프로젝트 id가 남고 오류가 없다

S22-1 서버 키 마운트 [명령]
- Given 서버에 키 디렉터리 `/etc/findtheatre/firebase/`(root:10001, `750`)와 키 파일(root:10001, `640`), `app.env`에 `FIREBASE_CREDENTIALS_PATH=/run/secrets/firebase/<파일명>`
- When  `deploy/compose.sh config`로 app 서비스를 보고, 앱을 다시 띄운다
- Then  app에 `/etc/findtheatre/firebase` → `/run/secrets/firebase` 읽기 전용 마운트가 있고, 앱(uid 10001)이 키를 읽어 S22의 로그가 남는다
- Then  키 디렉터리가 비어 있고 `FIREBASE_CREDENTIALS_PATH`가 비어 있으면 S21처럼 로그 발송기로 뜬다

## 10. 오래된 데이터 정리 (R10)
매일 90일이 지난 알림, 14일 동안 다시 등록되지 않은 토큰, 로그인이 끊긴 기기의 토큰(S16-2)을 지운다.

S23 정상 [테스트]
- Given 오늘 2026-12-20, 생성 91일 전 알림 1개와 89일 전 알림 1개
- Given 마지막 등록 15일 전 토큰 1개와 13일 전 토큰 1개
- When  정리 실행
- Then  91일 전 알림과 15일 전 토큰만 지워진다

## 11. 탈퇴 시 함께 삭제 (R11)
회원이 탈퇴하면 그 사용자의 알림·토큰·설정이 함께 지워진다. `User`와 `UserService`는 고치지 않는다.

S24 정상 [테스트]
- Given A와 B의 알림 각 2개
- When  `userRepository.delete(A)` 후 flush
- Then  A의 알림은 없고 B의 알림은 그대로다

S24-2 정상: 설정 [테스트]
- Given A와 B의 설정 각 1개
- When  `userRepository.delete(A)` 후 flush
- Then  A의 설정은 없고 B의 설정은 그대로다

S24-3 정상: 토큰 [테스트]
- Given A와 B의 토큰 각 1개
- When  `userRepository.delete(A)` 후 flush
- Then  A의 토큰은 없고 B의 토큰은 그대로다

## 12. 개발 서버 적용 (R12)
dev 서버에 스키마와 Firebase 키를 넣고 실제 푸시가 도착하는지 확인한다.

S25 스키마 [명령]
- Given dev DB 백업 완료
- When  `docs/sql/002_notifications.sql`(PR 1 머지 뒤)과 `003_device_tokens.sql`(PR 3 머지 뒤)을 `docs/sql/README.md`의 방식(`--single-transaction`, `ON_ERROR_STOP`)으로 적용
- Then  종료 코드 0, 확인 쿼리로 세 테이블과 `ON DELETE CASCADE` 외래키가 보인다

S26 실제 도착 [직접]
- Given 브라우저에서 토큰을 등록하고, 그 계정으로 내일 시작하는 공연을 찜함
- When  다음 날 오전 10시 스케줄러 실행 (또는 cron을 잠시 가까운 시각으로 바꿔 실행)
- Then  브라우저 탭을 닫은 상태에서 OS 알림이 뜨고, 누르면 공연 상세로 간다
- Then  알림함 API에 같은 알림이 있다

## 범위 밖
- 예매 오픈 알림 (예매 오픈일 데이터 출처가 없음)
- 공연 정보 변경 감지 알림
- 메일, SMS, 카카오 알림톡
- SSE, WebSocket 실시간 배지
- 알림 개별 삭제, 사용자가 알림 시점(D-n)을 바꾸는 기능
- 프론트 작업 (권한 요청, 서비스 워커, `getToken()`, 알림함 화면)
- README의 "예매 오픈 알림" 문구 수정
- 서버를 여러 대로 늘렸을 때의 분산 락(ShedLock)

## 작업 순서
1. 알림 테이블과 알림함 API — S1~S6, S24
   - 파일: `notification/Notification.java`, `NotificationType.java`, `NotificationRepository.java`, `NotificationService.java`, `NotificationController.java`, `notification/dto/*`, `common/exception/ErrorCode.java`(`NOTIFICATION_NOT_FOUND` 추가), `docs/sql/002_notifications.sql`(`notifications`, `target_date` 포함 최종 형태), `docs/sql/README.md`(파일 표)
   - 확인: `./gradlew test --tests '*Notification*'`
2. 알림 설정 API — S7, S8, S24-2
   - 파일: `notification/NotificationSetting.java`, `NotificationSettingRepository.java`, `NotificationSettingService.java`, `NotificationSettingController.java`, dto, `docs/sql/002_notifications.sql`(`notification_settings` 추가)
   - 확인: `./gradlew test --tests '*NotificationSetting*'`
3. 알림 생성 스케줄러와 정리 — S9~S13, S23(알림 부분)
   - 파일: `notification/ReminderGenerator.java`(생성, 새로 만든 알림 id를 `NotificationDispatcher`에 넘김), `NotificationDispatcher.java`(이 단계에서는 받은 id 수만 로그로 남김), `NotificationScheduler.java`(`@Profile({"dev","prod"})`, 10:00 생성, 03:30 정리), `NotificationMessages.java`(문구 모음)
   - 확인: `./gradlew test --tests '*Reminder*' --tests '*NotificationCleanup*'`
   - S13의 "발송 요청 0건"은 새 알림 id가 0개인 것으로 확인한다. 실제 발송 경로는 4단계 S17~S20이 확인한다.
4. 기기 토큰과 FCM 발송 — S14~S22, S23(토큰 부분), S24-3
   - 파일: `build.gradle`(`com.google.firebase:firebase-admin`), `notification/DeviceToken.java`, `DeviceTokenRepository.java`, `DeviceTokenService.java`, `DeviceTokenController.java`, `NotificationDispatcher.java`(토큰 조회와 발송), `PushSender.java`(인터페이스), `LoggingPushSender.java`, `FcmPushSender.java`, `config/FirebaseConfig.java`, `docs/sql/003_device_tokens.sql`(`device_tokens`), `application.yml`(`app.firebase.credentials-path`, `app.front-base-url`), `docs/docker/configuration.md`(새 환경변수)
   - 확인: `./gradlew build`, `./gradlew bootRun`(S21)

`002_notifications.sql`은 PR 1에서 알림·설정 테이블의 최종 형태로 확정하고, 서버에는 PR이 머지된 뒤 한 번만 적용한다. 이후 변경은 새 번호 스크립트로 하며, `device_tokens`는 PR 3의 `003_device_tokens.sql`로 추가한다. 같은 번호 스크립트를 다시 고치면 `deploy.sh`가 다시 멈추고, 재적용은 `already exists`로 실패하기 때문이다(PR #79 리뷰).

dev 서버 적용(S25, S26)은 코드 변경이 없는 사람 작업이다. 순서는 아래와 같다.
1. 팀 공용 Google 계정으로 Firebase 프로젝트를 만들고, 웹 앱을 등록하고, VAPID 키를 만든다. `firebaseConfig`와 VAPID 공개 키는 프론트 담당자에게 넘긴다.
2. 서비스 계정 JSON을 받아 dev 서버 호스트에 두고(권한 600), 컨테이너에 읽기 전용으로 마운트한다. `FIREBASE_CREDENTIALS_PATH`, `APP_FRONT_BASE_URL`을 서버 `.env`에 넣는다.
3. S25 스키마를 적용하고 배포한 뒤 S26을 확인한다.

## 브랜치·커밋
- 브랜치: `feat/notification`
- 커밋: 저장소 관례대로 `feat: 알림함 조회·읽음 API와 알림 테이블 추가` — 단계마다 1개 이상. 테스트만 추가하면 `test:`, 문서만 바꾸면 `docs:`
- 단계마다 체크리스트(해당 S번호)를 확인하고 보고한 뒤 다음 단계로 간다.

## 정한 것
- 알림 계기는 찜한 공연의 시작 D-1과 종료 D-3 두 종류다. 예매 오픈 알림은 데이터 출처가 없어 미룬다.
- 클라이언트는 웹이다. 전달은 알림함(DB, 원본)과 FCM 웹 푸시(보조)로 한다. SSE·WebSocket·메일은 쓰지 않는다.
- 이 작업은 백엔드만 한다. API 계약은 Swagger로 공유한다.
- 시점은 고정이고 매일 10:00(KST)에 한 번 생성한다. 사용자가 시점을 바꾸는 기능은 없다.
- 설정은 종류별 on/off이고 기본값은 켜짐이다. `User` 컬럼이 아니라 별도 테이블에 둔다.
- 중복은 `(user_id, performance_id, type, target_date)` 유니크 제약으로 막는다. 대상 날짜를 키에 넣어 공연이 연장되거나 시작일이 바뀌면 새 날짜로 다시 알린다(고침: 코드 리뷰에서 날짜가 바뀌면 알림이 오지 않는 문제를 발견). `target_date`는 응답과 푸시 데이터에 넣지 않는다. 서버가 한 대라 분산 락은 넣지 않는다.
- 오픈런·`endDate` 없는 공연은 종료 알림에서 빼고, D-n이 지난 뒤 찜한 공연은 소급하지 않는다. 날짜는 발송일의 최신 값으로 판단하고, 찜을 취소해도 보낸 알림은 남긴다.
- 토큰은 사용자당 여러 개이고 upsert로 등록한다. 발송 응답이 `UNREGISTERED`일 때만 바로 지우고, 14일 동안 다시 등록되지 않으면 정리한다(고침: 처음엔 60일이었으나, 로그아웃 없이 떠난 기기가 세션이 끝난 뒤에도 푸시를 받아 refresh 토큰 유효 기간과 맞췄다. PR #82 리뷰). `INVALID_ARGUMENT`는 메시지 내용 오류에도 나올 수 있어 로그만 남긴다(고침: 리뷰에서 payload 버그 하나로 토큰이 전부 지워질 위험을 발견).
- 알림함 API는 목록, 안 읽은 개수, 하나 읽음, 전체 읽음이다. 목록은 페이지네이션 없이 최신순 최대 200개를 준다. 90일이 지나면 지운다.
- 읽음 처리 API는 둘 다 만들고, 언제 부를지는 프론트가 정한다.
- 발송은 스케줄러 안에서 동기로 한다. 알림을 먼저 커밋하고 multicast로 보내며, 실패하면 로그만 남기고 재시도하지 않는다.
- 문구는 백엔드가 만들어 저장한다. 프론트 화면 구조에 맞춰 공연명(`performanceName`)과 뒤에 붙는 문구(`message`)로 나눈다. 응답과 푸시 데이터에 `type`, `performanceId`를 함께 담는다. 푸시는 제목을 공연명, 본문을 `message`로 조립한다. 푸시 클릭 주소만 `app.front-base-url` + `/detail/{id}`로 만든다.
- 프론트에 전달할 내용은 이 문서의 `프론트와 맞출 것`에 남긴다.
- Firebase 프로젝트는 팀 공용 계정으로 만든다. 서비스 계정 JSON은 커밋하지 않고, 서버 파일 마운트 + `FIREBASE_CREDENTIALS_PATH`로 넘긴다. 키가 없으면 로그 발송기를 쓴다. dev부터 적용한다.
- 세 테이블은 user·performance 외래키에 `ON DELETE CASCADE`를 걸어 탈퇴를 처리한다. `User`와 `deleteUser()`는 고치지 않는다.

## 가정
- API 경로는 `/api/notifications`, `/api/notification-settings`, `/api/device-tokens`다. 토큰 삭제는 토큰이 접근 로그에 남지 않게 쿼리 문자열이 아니라 본문으로 받는다.
- 푸시는 마지막에 로그인한 기기에만 보낸다. 지금 로그인이 한 기기에서만 유지되는 것과 맞춘다. 끊긴 기기의 토큰은 로그인 때 지우지 않고 발송 직전과 매일 정리 때 거른다. 로그인 때 지우면 `login()`의 읽기 전용 트랜잭션이 연결을 하나 더 잡아 동시 로그인이 몰릴 때 멈출 수 있고, 비동기로 빼면 방금 등록한 토큰을 지울 수 있다. 이 방식은 `AuthService`를 고치지 않는다(PR #79 리뷰).
- 남의 토큰을 삭제하려 하면 아무것도 하지 않고 204를 돌려준다. 토큰이 존재하는지 알려 주지 않기 위해서다.
- 알림 생성은 시작 알림과 종료 알림을 각각 따로 처리한다. 한 종류에서 오류가 나도 다른 종류는 진행한다.
- 알림을 커밋한 뒤 발송 전에 앱이 죽으면 그 알림의 푸시는 다시 보내지 않는다. 알림함에는 남는다.
- 스케줄러는 `KopisSyncScheduler`처럼 `@Profile({"dev","prod"})`, `zone = "Asia/Seoul"`로 둔다. 로컬과 테스트에서는 서비스 메서드를 `Clock`을 넣어 직접 부른다(`support/MutableClock` 사용).
- 새 엔티티의 외래키에는 `@OnDelete(action = CASCADE)`를 붙인다. 로컬(`ddl-auto: update`)에서도 서버와 같은 `ON DELETE CASCADE`가 생기게 하기 위해서다.
- 정리 배치는 03:30(KST)에 돈다. KOPIS 동기화(04:00/06:00)와 겹치지 않는다.
- FCM 발송 응답의 토큰별 오류 중 `UNREGISTERED`만 토큰 삭제 사유로 본다. 나머지(`INVALID_ARGUMENT`, `UNAVAILABLE`, `INTERNAL` 등)는 WARN 로그만 남긴다(고침: 리뷰 결과).
- 사용자당 토큰은 최대 10개다. 넘으면 마지막 등록 시각이 가장 오래된 토큰을 지운다. 토큰 문자열은 비어 있으면 안 되고, 공백 없는 ASCII 문자로 최대 2048자다(400). (고침: 처음엔 4096자였으나 token 유니크 B-tree 인덱스 항목 한도(약 2704바이트)를 넘으면 저장 시 500이 나서 줄였다. FCM 토큰은 200자 안팎이다)

## 참고
- 프론트 `origin/main`(2026-12-19 조회): 알림함 `src/app/notification/`과 헤더 `useUnreadNotifications`가 목 데이터(`src/shared/mocks/notification.ts`)로 동작한다. 임시 타입 `AppNotification`은 `id`, `performanceId`, `highlight`, `body`, `read`, `createdAt`이고, 행을 누르면 `/detail/{performanceId}`로 간다. Firebase, 서비스 워커, 읽음 처리 호출은 없다.
- `README.md`의 주요 기능에 "푸시 알림 — 찜한 공연의 예매 오픈 알림", 기술 스택에 FCM이 있다. `build.gradle`에는 Firebase 의존성이 없다.
- `Performance`에는 `startDate`, `endDate`, `openRun`이 있고 예매 오픈 일시 필드는 없다.
- `Wishlist`는 user↔performance이고, 찜 외래키는 DB에서 `ON DELETE CASCADE`다(`docs/sql/wishlists.sql`). `UserService.deleteUser()`는 `userRepository.delete(user)`만 부른다.
- KOPIS 동기화는 prod 04:00, dev 06:00(KST)이고 `@Profile({"dev","prod"})`다(`KopisSyncScheduler`). `@EnableScheduling`은 `config/SchedulingConfig`에 있다.
- 서버는 `ddl-auto: validate`라 스키마는 `docs/sql`의 번호 스크립트로 적용한다. 알림은 `002`(알림·설정)와 `003`(기기 토큰)을 쓴다. validate는 `ON DELETE` 동작을 검사하지 않으므로 확인 쿼리로 직접 본다(`docs/sql/README.md`).
- 인증 사용자는 `@AuthenticationPrincipal Long userId`로 받고, 오류는 `ErrorCode` + ProblemDetail(RFC 9457)로 낸다(`WishlistController`).
- 시각은 `config/ClockConfig`의 `Clock` 빈과 `PerformanceStatus.today(Clock)`로 KST 기준을 쓴다. `BaseEntity.createdAt`은 `LocalDateTime`(KST 벽시계)이므로, 응답에서는 `common/util/KstTime.toOffsetDateTime`으로 `+09:00`을 붙인다(찜 API와 같다).
- Maven Central의 `com.google.firebase:firebase-admin` 최신 버전은 9.12.0이고 이것을 쓴다(2026-12-19 다시 조회, 처음 적은 9.9.0은 틀렸다). firebase-admin은 Jackson 2를 끌어와 Spring Boot 4의 Jackson 3과 함께 들어간다([firebase-admin-java#1231](https://github.com/firebase/firebase-admin-java/issues/1231), 열린 이슈). 그 밖의 충돌(Netty, Guava 등)은 **확인 안 함**이다. 4단계 시작 때 `./gradlew dependencies`와 `contextLoads`로 확인한다.
- FCM 문서 확인(2026-12-19): 메시지는 기본 최대 4주 보관된다([lifespan](https://firebase.google.com/docs/cloud-messaging/customize-messages/setting-message-lifespan)). 270일 비활성 만료는 Android 규칙이고, 웹 토큰은 `getToken()`을 부를 때만 갱신되며, 오래된 토큰의 기준은 서비스가 정한다(기본 1개월, [manage-tokens](https://firebase.google.com/docs/cloud-messaging/manage-tokens)). 프론트가 접속마다 다시 등록하므로 정리 기준은 refresh 토큰과 같은 14일로 둔다(2026-12-22 고침, PR #82 리뷰). `INVALID_ARGUMENT`는 "message too big, invalid data key, invalid TTL"에도 나온다([ErrorCode](https://firebase.google.com/docs/reference/fcm/rest/v1/ErrorCode)). `UNREGISTERED`만 삭제 사유로 보는 결정과 맞다.
