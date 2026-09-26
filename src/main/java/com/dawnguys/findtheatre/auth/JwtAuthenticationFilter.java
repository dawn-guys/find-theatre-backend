package com.dawnguys.findtheatre.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Date;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

	private final JwtTokenProvider jwtTokenProvider;
	private final AuthService authService;

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {

		String token = resolveToken(request);

		// 서명/만료가 유효해도 refresh token이면 여기서 인증 처리하지 않는다.
		// refresh token은 /api/auth/refresh 전용이고, 그게 아니면 만료(30분)보다
		// 훨씬 긴 14일짜리 토큰이 access token 대신 계속 쓰일 수 있게 된다.
		if (token != null && jwtTokenProvider.validateToken(token) && jwtTokenProvider.isAccessToken(token)) {
			Long userId = jwtTokenProvider.getUserId(token);
			Date issuedAt = jwtTokenProvider.getIssuedAt(token);

			// 이 토큰이 발급된 이후, 같은 사용자가 다른 곳에서 새로 로그인했거나
			// 로그아웃했다면(마지막 로그인/로그아웃 시각이 더 최신이면), 이 토큰은
			// 만료 전이라도 더 이상 유효하지 않은 것으로 취급한다.
			if (!authService.isTokenIssuedBeforeLastLogin(userId, issuedAt)) {
				UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
						userId, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
				SecurityContextHolder.getContext().setAuthentication(authentication);
			}
		}

		filterChain.doFilter(request, response);
	}

	private String resolveToken(HttpServletRequest request) {
		String bearerToken = request.getHeader("Authorization");
		if (bearerToken != null && bearerToken.startsWith("Bearer ")) {
			return bearerToken.substring(7);
		}
		return null;
	}
}