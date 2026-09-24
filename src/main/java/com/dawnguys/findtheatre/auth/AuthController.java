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

	@Operation(summary = "로그인")
	@PostMapping("/login")
	public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
		String clientIp = httpRequest.getRemoteAddr();
		return ResponseEntity.ok(authService.login(request, clientIp));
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