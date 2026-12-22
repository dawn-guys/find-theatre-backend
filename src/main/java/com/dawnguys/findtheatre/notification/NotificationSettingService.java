package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.notification.dto.NotificationSettingRequest;
import com.dawnguys.findtheatre.notification.dto.NotificationSettingResponse;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationSettingService {

	private static final NotificationSettingResponse DEFAULT_SETTINGS = new NotificationSettingResponse(true, true);

	private final NotificationSettingRepository notificationSettingRepository;
	private final Clock clock;

	@Transactional(readOnly = true)
	public NotificationSettingResponse getSettings(Long userId) {
		return notificationSettingRepository.findByUserId(userId)
				.map(setting -> new NotificationSettingResponse(setting.isStartReminder(), setting.isEndReminder()))
				.orElse(DEFAULT_SETTINGS);
	}

	@Transactional
	public void updateSettings(Long userId, NotificationSettingRequest request) {
		notificationSettingRepository.upsert(userId, request.startReminder(), request.endReminder(),
				LocalDateTime.now(clock));
	}
}
