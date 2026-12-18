package com.dawnguys.findtheatre.notification;

import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class NotificationDispatcher {

	public void dispatch(List<Long> notificationIds) {
		log.info("발송할 새 알림 {}건", notificationIds.size());
	}
}
