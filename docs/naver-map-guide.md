# 네이버 지도(NCP Maps) API 연동 가이드

지도 검색 기능은 네이버 클라우드 플랫폼(NCP)의 Maps API를 사용합니다. 인증 정보(Client ID/Secret)는 `.gitignore` 대상인 프로젝트 루트 `.env`(서버는 서버 환경 파일)에만 넣고, 이 문서나 코드 저장소에는 절대 직접 적지 않습니다.

## 1. NCP에서 API 인증 정보 발급받기

1. [NCP 콘솔](https://console.ncloud.com/)에 로그인 (팀 계정 또는 본인 계정)
2. Console → **AI·NAVER API** → **Application** 메뉴로 이동
3. 사용할 Application 선택 (없다면 팀 담당자에게 등록 요청)
4. 등록된 Maps 관련 API(예: Geocoding, Reverse Geocoding 등)와 **인증 정보(Authentication Information)** 탭에서 아래 두 값을 확인
   - `Client ID`
   - `Client Secret`

> 팀 공용 키가 있다면 새로 발급받지 말고 팀 Notion/단톡방에서 기존 값을 공유받으세요.

## 2. 로컬 환경설정에 추가하기

프로젝트 루트 `.env`의 아래 두 변수에 1번에서 발급받은 값을 넣습니다. (`.env`가 없다면 `cp .env.example .env`)

```properties
NAVER_MAP_CLIENT_ID=발급받은_Client_ID
NAVER_MAP_CLIENT_SECRET=발급받은_Client_Secret
```

- 값을 따옴표로 감싸지 않습니다.
- `application.yml`이 이 변수를 `naver-map.client-id`, `naver-map.client-secret`으로 연결하고, `base-url`(`https://maps.apigw.ntruss.com`)도 이미 설정돼 있어 별도로 추가하지 않아도 됩니다.
- 값이 비어 있어도 앱은 뜨지만, 지도 API 호출 시 인증 오류가 납니다.

## 3. 설정 확인

- `NaverMapProperties`(`naver-map` prefix)가 `base-url`, `client-id`, `client-secret`을 바인딩합니다.
- `NaverMapClientConfig`가 이 값으로 `X-NCP-APIGW-API-KEY-ID`, `X-NCP-APIGW-API-KEY` 헤더를 채운 `RestClient`를 만듭니다.
- 키가 비어있거나 잘못되면 지도 관련 API 호출 시 인증 오류(401/403)가 발생합니다.

## 참고

- `client-id`, `client-secret`은 민감 정보이므로 이 문서, 코드, PR 어디에도 실제 값을 적지 않습니다. 팀 Notion 또는 단톡방에서 확인하세요.
- 로컬 전체 설정은 [`local-setup-guide.md`](./docker/local-setup-guide.md), 변수 목록은 [`configuration.md`](./docker/configuration.md) 참고
