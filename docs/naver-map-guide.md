# 네이버 지도(NCP Maps) API 연동 가이드

지도 검색 기능은 네이버 클라우드 플랫폼(NCP)의 Maps API를 사용합니다. 인증 정보(Client ID/Secret)는 `.gitignore` 대상인 `application-local.yml`에만 넣고, 이 문서나 코드 저장소에는 절대 직접 적지 않습니다.

## 1. NCP에서 API 인증 정보 발급받기

1. [NCP 콘솔](https://console.ncloud.com/)에 로그인 (팀 계정 또는 본인 계정)
2. Console → **AI·NAVER API** → **Application** 메뉴로 이동
3. 사용할 Application 선택 (없다면 팀 담당자에게 등록 요청)
4. 등록된 Maps 관련 API(예: Geocoding, Reverse Geocoding 등)와 **인증 정보(Authentication Information)** 탭에서 아래 두 값을 확인
   - `Client ID`
   - `Client Secret`

> 팀 공용 키가 있다면 새로 발급받지 말고 팀 Notion/단톡방에서 기존 값을 공유받으세요.

## 2. 로컬 환경설정에 추가하기

`src/main/resources/application-local.yml`에 아래 항목을 추가합니다. (`application.yml`에는 `base-url`만 있고, 키 값은 여기에 넣습니다.)

```yaml
naver-map:
  client-id: ""
  client-secret: ""
```

- `client-id`, `client-secret` 자리에 1번에서 발급받은 값을 넣으세요.
- `base-url`은 `application.yml`에 이미 `https://maps.apigw.ntruss.com`으로 설정되어 있어 별도로 추가하지 않아도 됩니다.

## 3. 설정 확인

- `NaverMapProperties`(`naver-map` prefix)가 `base-url`, `client-id`, `client-secret`을 바인딩합니다.
- `NaverMapClientConfig`가 이 값으로 `X-NCP-APIGW-API-KEY-ID`, `X-NCP-APIGW-API-KEY` 헤더를 채운 `RestClient`를 만듭니다.
- 키가 비어있거나 잘못되면 지도 관련 API 호출 시 인증 오류(401/403)가 발생합니다.

## 참고

- `client-id`, `client-secret`은 민감 정보이므로 이 문서, 코드, PR 어디에도 실제 값을 적지 않습니다. 팀 디코방에서 자료공유 채널에서 확인하세요.
- 로컬 전체 설정 예시는 [`local-setup-guide.md`](./docker/local-setup-guide.md) 참고
