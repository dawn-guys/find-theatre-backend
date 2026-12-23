package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.auth.AuthService;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeviceTokenSessionService {

	private final AuthService authService;
	private final DeviceTokenRepository deviceTokenRepository;

	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public List<DeviceToken> keepConnected(List<DeviceToken> tokens) {
		List<DeviceToken> connected = new ArrayList<>();
		List<DeviceToken> disconnected = new ArrayList<>();
		for (DeviceToken token : tokens) {
			Date registeredAt = Date.from(token.getLastRegisteredAt().atZone(PerformanceStatus.ZONE).toInstant());
			if (authService.isTokenIssuedBeforeLastLogin(token.getUser().getId(), registeredAt)) {
				disconnected.add(token);
			} else {
				connected.add(token);
			}
		}

		// 묶음 전체의 판정이 끝난 뒤 조회 당시 등록 정보가 그대로인 토큰만 지운다.
		for (DeviceToken token : disconnected) {
			try {
				deviceTokenRepository.deleteIfRegistrationMatches(
						token.getId(), token.getUser().getId(), token.getLastRegisteredAt());
			} catch (RuntimeException exception) {
				log.error("로그인이 끊긴 기기 토큰 삭제 실패 (토큰 ID: {}, 예외: {})",
						token.getId(), exception.getClass().getSimpleName());
			}
		}
		return connected;
	}
}
