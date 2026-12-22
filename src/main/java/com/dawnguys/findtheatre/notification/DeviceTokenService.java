package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DeviceTokenService {

	private static final int MAX_TOKENS_PER_USER = 10;

	private final DeviceTokenRepository deviceTokenRepository;
	private final Clock clock;

	@Transactional
	public void register(Long userId, String token) {
		deviceTokenRepository.lockOwner(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
		deviceTokenRepository.upsert(userId, token, LocalDateTime.now(clock.withZone(PerformanceStatus.ZONE)));
		deviceTokenRepository.deleteExcessTokens(userId, MAX_TOKENS_PER_USER);
	}

	@Transactional
	public void delete(Long userId, String token) {
		deviceTokenRepository.deleteForOwner(userId, token);
	}
}
