package com.dawnguys.findtheatre.auth;

import com.dawnguys.findtheatre.auth.dto.LoginRequest;
import com.dawnguys.findtheatre.auth.dto.OAuthExchangeRequest;
import com.dawnguys.findtheatre.auth.dto.RefreshTokenRequest;
import com.dawnguys.findtheatre.auth.dto.TokenResponse;
import com.dawnguys.findtheatre.config.SwaggerConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth", description = "인증 API")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

	private final AuthService authService;

	// 리버스 프록시/로드밸런서 뒤에 배포되면 request.getRemoteAddr()는 프록시 자신의 주소를
	// 반환해서, IP 기반 로그인 잠금이 사실상 모든 요청을 "같은 IP"로 취급하게 되어 무력화된다.
	// X-Forwarded-For를 신뢰할지는 실제로 그런 프록시 뒤에 있을 때만 켜야 한다 - 직접 노출된
	// 서버에서 이 헤더를 그냥 믿으면, 클라이언트가 헤더 값을 마음대로 조작해 매 요청마다
	// 다른 IP인 척하며 로그인 잠금을 우회할 수 있다. 기본값은 false(직접 노출 기준).
	@Value("${app.security.trust-forwarded-header:false}")
	private boolean trustForwardedHeader;

	@Operation(summary = "로그인")
	@PostMapping("/login")
	public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request,
			HttpServletRequest httpRequest) {
		String clientIp = resolveClientIp(httpRequest);
		return ResponseEntity.ok(authService.login(request, clientIp));
	}

	private String resolveClientIp(HttpServletRequest request) {
		if (trustForwardedHeader) {
			String forwardedFor = request.getHeader("X-Forwarded-For");
			if (forwardedFor != null && !forwardedFor.isBlank()) {
				// 리버스 프록시(Nginx 등)는 원래 헤더 값 뒤에 자신이 실제로 연결받은
				// 주소(클라이언트가 조작할 수 없는 값)를 덧붙인다. 그래서 헤더 안에서
				// "맨 앞" 값은 클라이언트가 마음대로 써넣을 수 있는 반면, "맨 뒤" 값은
				// 우리 프록시가 직접 확인한 접속 주소라 믿을 수 있다.
				// (프록시를 여러 단 거치는 구조라면 신뢰하는 프록시 수만큼 뒤에서 세야 한다.)
				String[] parts = forwardedFor.split(",");
				return parts[parts.length - 1].trim();
			}
		}
		return request.getRemoteAddr();
	}

	@Operation(summary = "토큰 재발급")
	@PostMapping("/refresh")
	public ResponseEntity<TokenResponse> refresh(@RequestBody RefreshTokenRequest request) {
		return ResponseEntity.ok(authService.refresh(request));
	}

	@Operation(summary = "로그아웃")
	@SecurityRequirement(name = SwaggerConfig.BEARER_AUTH)
	@PostMapping("/logout")
	public ResponseEntity<Void> logout(Authentication authentication) {
		Long userId = (Long) authentication.getPrincipal();
		authService.logout(userId);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "소셜 로그인 코드 교환", description = "소셜 로그인 성공 후 발급된 1회용 코드를 실제 토큰으로 교환한다.")
	@PostMapping("/oauth/exchange")
	public ResponseEntity<TokenResponse> exchangeOAuthCode(@RequestBody OAuthExchangeRequest request) {
		return ResponseEntity.ok(authService.exchangeOAuthCode(request.code()));
	}
}