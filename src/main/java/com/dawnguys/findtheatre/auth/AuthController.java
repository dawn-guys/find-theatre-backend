package com.dawnguys.findtheatre.auth;

import com.dawnguys.findtheatre.auth.dto.LoginRequest;
import com.dawnguys.findtheatre.auth.dto.OAuthExchangeRequest;
import com.dawnguys.findtheatre.auth.dto.RefreshTokenRequest;
import com.dawnguys.findtheatre.auth.dto.TokenResponse;
import com.dawnguys.findtheatre.auth.oauth.OAuth2LoginSuccessHandler;
import com.dawnguys.findtheatre.config.SwaggerConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CookieValue;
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

	@Operation(summary = "로그인")
	@PostMapping("/login")
	public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request,
			HttpServletRequest httpRequest) {
		// 클라이언트 IP 추출은 애플리케이션 코드가 아니라 server.tomcat.remoteip
		// 설정(RemoteIpValve)에 위임한다. 신뢰하는 프록시 대역(internal-proxies)에서
		// 온 요청만 X-Forwarded-For를반영해 getRemoteAddr()를 실제 클라이언트 IP로
		// 바꿔주기 때문에, 여기서는 항상 getRemoteAddr()만 쓰면 된다.
		return ResponseEntity.ok(authService.login(request, httpRequest.getRemoteAddr()));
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

	@Operation(summary = "소셜 로그인 코드교환", description = "소셜 로그인 성공 후 발급된 1회용 코드를 실제 토큰으로 교환한다.")
	@PostMapping("/oauth/exchange")
	public ResponseEntity<TokenResponse> exchangeOAuthCode(
			@RequestBody OAuthExchangeRequest request,
			@CookieValue(value = OAuth2LoginSuccessHandler.OAUTH_CODE_VERIFIER_COOKIE, required = false) String verifier,
			HttpServletResponse response) {
		TokenResponse tokenResponse = authService.exchangeOAuthCode(request.code(), verifier);

		// 1회용 verifier 쿠키는 사용 후 즉시 만료시켜 브라우저에 남지 않게 한다.
		Cookie expiredCookie = new Cookie(OAuth2LoginSuccessHandler.OAUTH_CODE_VERIFIER_COOKIE, "");
		expiredCookie.setHttpOnly(true);
		expiredCookie.setSecure(true);
		expiredCookie.setPath("/");
		expiredCookie.setMaxAge(0);
		response.addCookie(expiredCookie);

		return ResponseEntity.ok(tokenResponse);
	}
}