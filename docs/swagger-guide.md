# Swagger(OpenAPI) 가이드 — 병렬 개발용

각자 도메인을 맡아 동시에 작업하는 지금 시점의 목표는 "예쁜 문서"가 아니라 **서로의 API 스펙이 안 맞을 때 빨리 알아채는 것**입니다. 이 가이드는 그 기준으로 정리했습니다.

## 접속 방법

앱을 띄우면 별도 로그인 없이 바로 접속됩니다.

- Swagger UI: `http://localhost:8080/swagger-ui/index.html` (또는 `/swagger-ui.html`)
- OpenAPI 스펙(JSON): `http://localhost:8080/v3/api-docs`

`SecurityConfig`에서 `/swagger-ui/**`, `/v3/api-docs/**` 는 인증 없이 열어뒀습니다. 그 외 API는 `anyRequest().authenticated()`라 JWT 인증이 붙기 전까지는 Swagger UI에서 호출해도 403이 날 수 있습니다 — 정상입니다.

**서버(개발·운영)에서 볼 때**: `https://<서버 도메인>/swagger-ui.html`로 엽니다. 서버에서는 앞단의 Caddy가 API 문서를 팀 전용 계정으로 막아 두었기 때문에, 브라우저에 아이디·비밀번호 입력 창이 뜹니다. 계정은 팀 비밀번호 관리 도구에 있습니다. 이 계정은 문서를 여는 데만 쓰고, Swagger UI에서 API를 호출할 때의 로그인(JWT)과는 별개입니다. 자세한 내용은 [서버 배포 가이드](docker/server-deploy-guide.md)의 'API 문서 계정'을 보세요.

## 도메인 그룹

Swagger UI 우측 상단 드롭다운에서 그룹을 골라서 보면 됩니다. 그룹은 사용 흐름별로 나뉘어 있고, `SwaggerGroupConfig`에 등록되어 있습니다.

| 그룹 | 경로 프리픽스 |
| --- | --- |
| 00. 전체 | `/api/**` |
| 01. 인증·회원 | `/api/auth/**`, `/api/email/**`, `/api/users/**` |
| 02. 공연 | `/api/performances/**` |
| 03. 극장·지도 | `/api/theatres/**` |
| 04. 찜 | `/api/wishlists`, `/api/wishlists/**`, `/api/performances/*/wishlist` |

이메일 인증 → 회원가입 → 로그인은 모두 "01. 인증·회원" 한 그룹에서 순서대로 호출할 수 있습니다.

**컨트롤러 경로가 01~04의 프리픽스와 안 맞으면 "00. 전체"에만 나오고 흐름별 그룹에는 안 보입니다.** "내 API가 그룹에 안 보여요"라는 문제가 생기면 `@RequestMapping` 경로부터 확인하세요. 새 도메인이 추가되면 `SwaggerGroupConfig`에 그룹을 새로 만들거나 기존 그룹의 `pathsToMatch`를 늘리면 됩니다.

## 컨트롤러 작성 규칙 (필수 최소한)

지금 단계에서 응답 예시, 에러 코드까지 다 달면 시간이 너무 듭니다. 아래 두 개만 필수로 답니다.

```java
@Tag(name = "Performance", description = "공연 조회 API")
@RestController
@RequestMapping("/api/performances")
@RequiredArgsConstructor
public class PerformanceController {

    private final PerformanceService performanceService;

    @Operation(summary = "공연 단건 조회")
    @GetMapping("/{id}")
    public PerformanceResponse getPerformance(@PathVariable Long id) {
        return performanceService.getPerformance(id);
    }
}
```

**필수**
- 컨트롤러 클래스에 `@Tag(name = "...", description = "...")` 한 번
- 메서드마다 `@Operation(summary = "...")` 한 줄

**지금은 생략 (나중에 필요해지면 추가)**
- `@ApiResponse` (응답 코드별 설명) — 공통 예외 처리(`GlobalExceptionHandler`)가 아직 없어서 지금 달아도 곧 바뀝니다.
- `@Schema` (필드별 설명) — DTO가 record라 필드명 자체가 이미 어느 정도 설명이 됩니다.
- 요청/응답 예시(`@ExampleObject`) — API 스펙이 안정되면 추가합니다.

## 병렬 개발에서 이렇게 씁니다

- **개발 중**: 각자 로컬에서 Swagger UI 켜두고, 본인 그룹만 보면서 API 틀을 확인합니다.
- **연동 시점**: 프론트 담당이 각 도메인 그룹을 보고 요청/응답 형태를 미리 파악합니다. 실제 코드 짜기 전에 스펙만으로 소통 가능합니다.
- **PR 리뷰 시**: 코드만 보지 않고 Swagger UI를 같이 열어서 "이 API가 실제로 이렇게 나가는구나"를 확인하면 리뷰가 빨라집니다.

## 설정 파일 위치

- `src/main/java/com/dawnguys/findtheatre/config/SwaggerConfig.java` — API 제목/설명/버전, JWT Bearer 인증 스킴 등록
- `src/main/java/com/dawnguys/findtheatre/config/SwaggerGroupConfig.java` — 도메인별 그룹 분리
- `src/main/resources/application.yml` — `springdoc.*` 공통 설정 (정렬 순서, 기본 media type 등)

## 다음에 정리할 것 (지금은 생략)

- 공통 에러 응답 스펙 — `GlobalExceptionHandler`에 `@ExceptionHandler`가 채워지면 그때 `@ApiResponse`로 에러 코드/메시지 문서화
- 인증 필요 API와 불필요 API 구분 표시 — JWT 인증이 실제로 붙으면 공개 API에 `@SecurityRequirement(name = "")`로 예외 지정
- API 버전 관리 전략

지금은 그룹 분리 + 최소 어노테이션(`@Tag`, `@Operation`)만으로 충분합니다. 과하게 준비하지 않아도 됩니다.
