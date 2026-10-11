# 네이버 API HUB 지역 검색 연동 가이드

지도 검색에서 "강남역", "코엑스"처럼 주소가 아닌 **역·랜드마크 이름**을 찾을 때 NAVER API HUB의 지역 검색 API를 사용합니다. 지도(Geocoding)와는 **별도 서비스이고 인증 키도 별도**입니다. 키 값은 이 문서, 코드, PR 어디에도 적지 않습니다.

## 1. 키 받기

팀에서 공용으로 쓰는 키가 이미 발급돼 있습니다. **새로 발급받지 말고** 팀 디코방에서 `Client ID`, `Client Secret`을 공유받으세요.

- 키 재발급이나 이용 한도 변경이 필요하면 NCP 콘솔의 `All Services > Application Services > NAVER API HUB > Application` 메뉴에서 확인합니다. (메뉴 이름은 개편으로 달라질 수 있습니다)

## 2. 로컬 설정

프로젝트 루트의 `.env`에 아래 두 줄을 추가합니다. (`.env`는 Git에서 제외됩니다)

```
NAVER_API_HUB_CLIENT_ID=공유받은 Client ID
NAVER_API_HUB_CLIENT_SECRET=공유받은 Client Secret
```

- 작성 규칙은 기존과 같습니다: `KEY=value` 한 줄, 따옴표·`export` 금지. ([`configuration.md`](./docker/configuration.md) 참고)
- API 주소(`naver-api-hub.base-url`)는 `application.yml`에 커밋돼 있어 따로 넣지 않습니다.
- 앱을 다시 시작해야 값이 반영됩니다.

## 3. 호출 확인

```bash
set -a; source .env; set +a
curl --get 'https://naverapihub.apigw.ntruss.com/search/v1/local' \
  --data-urlencode 'query=강남역' \
  --data-urlencode 'display=3' \
  -H "X-NCP-APIGW-API-KEY-ID: $NAVER_API_HUB_CLIENT_ID" \
  -H "X-NCP-APIGW-API-KEY: $NAVER_API_HUB_CLIENT_SECRET"
```

- 한글은 `--data-urlencode`로 보내야 합니다. 주소에 그대로 넣으면 400이 납니다.
- `items`가 나오면 정상입니다. `mapx`(경도), `mapy`(위도)는 **10^7을 곱한 정수**로 옵니다. (예: `1270283493` → `127.0283493`)

## 4. 검색에서 쓰이는 방식

검색 순서는 아래와 같고, 마지막 단계에서 지역 검색을 씁니다.

1. 지역명(시·도, 구·군) 매칭
2. 극장명·공연명 매칭
3. 주소(Geocoding)
4. **역·랜드마크(지역 검색)**
5. 모두 없으면 빈 결과

- 역·랜드마크를 찾으면 `type: LOCATION` + 좌표를 돌려줍니다. 프론트가 지도를 그 좌표로 옮기면, 지도 이동 시 자동 조회로 주변 극장이 나옵니다.
- 지역 검색은 음식점 같은 업체도 돌려주므로, 결과의 `category`가 **허용 목록으로 시작하는 것만** 사용합니다. 허용 목록은 `TheatreService`의 `PLACE_CATEGORIES`입니다.
  - `교통,운수`(역, 터미널), `공공,사회기관`(시청, 구청), `문화,예술`(컨벤션센터 등), `쇼핑,유통>쇼핑복합시설`
  - 어떤 장소가 검색되지 않으면 위 curl로 `category`를 확인하고 필요한 분류를 `PLACE_CATEGORIES`에 추가합니다.
- 키가 비어 있으면 지역 검색만 건너뛰고, 나머지 검색은 그대로 동작합니다.

## 5. 서버 배포

개발·운영 서버의 환경 파일(`/etc/findtheatre/app.env`)에 위 두 변수를 추가하고 앱을 다시 시작합니다. 값이 없으면 서버에서 역·랜드마크 검색만 동작하지 않습니다.

## 6. 문제 해결

| 증상 | 원인 / 해결 |
| --- | --- |
| `503` / `GEOCODING_FAILED` | 서버 로그에서 `위치 검색 실패` 아래 줄을 봅니다. `GeocodingClient`면 지도 키, `NaverLocalSearchClient`면 지역 검색 키 문제입니다. |
| `401 Authentication information are missing` | 해당 키가 앱에 전달되지 않음. `.env` 값과 앱 재시작 여부를 확인합니다. |
| `.env`에 값을 넣었는데 `401`이 계속됨 | 터미널에서 `source .env`로 내보낸 빈 값이 남아 `.env`보다 우선합니다. `unset NAVER_API_HUB_CLIENT_ID NAVER_API_HUB_CLIENT_SECRET` 후 다시 실행합니다. |
| `curl`은 되는데 앱만 안 됨 | 위와 같은 원인이 많습니다. 앱을 띄우는 터미널에서는 `source .env`를 하지 않습니다. |

## 참고

- 지역 검색 응답의 `Content-Type`이 `text/plain`이라 `NaverLocalSearchClient`는 응답을 문자열로 받아 직접 JSON으로 변환합니다.
- 하루 호출 한도는 25,000회이고, 한 번에 최대 5건(`display`)까지 받을 수 있습니다.
- 비밀값은 이 문서, 코드, PR에 실제 값을 적지 않습니다.
- [`naver-map-guide.md`](./naver-map-guide.md) (지도·Geocoding 키)