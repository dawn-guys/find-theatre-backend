package com.dawnguys.findtheatre.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * JWT 인증이 구현되기 전까지 로컬에서만 쓰는 임시 인증 필터.
 * {@code X-Dev-User-Id} 헤더 값을 principal(사용자 id)로 SecurityContext에 넣는다.
 * SecurityConfig에서 local 프로필일 때만 등록한다. (빈으로 등록하면 서블릿 필터로 자동 등록되므로 일부러 빈이 아니다.)
 *
 * JWT 필터도 principal에 사용자 id(Long)를 넣으면, 컨트롤러의 {@code @AuthenticationPrincipal Long userId}는 수정 없이 동작한다.
 */
public class LocalDevAuthenticationFilter extends OncePerRequestFilter {

	public static final String HEADER = "X-Dev-User-Id";

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {
		String userId = request.getHeader(HEADER);
		if (userId != null && userId.matches("\\d+")) {
			UsernamePasswordAuthenticationToken authentication =
					UsernamePasswordAuthenticationToken.authenticated(Long.valueOf(userId), null, List.of());
			SecurityContextHolder.getContext().setAuthentication(authentication);
		}
		filterChain.doFilter(request, response);
	}
}
