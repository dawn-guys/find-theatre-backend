package com.dawnguys.findtheatre.notification;

import java.time.LocalDate;

final class NotificationMessages {

	static final String START_REMINDER = "공연이 내일 시작해요.";

	private NotificationMessages() {
	}

	static String endReminder(LocalDate endDate) {
		return "공연이 " + endDate.getMonthValue() + "월 " + endDate.getDayOfMonth() + "일에 끝나요.";
	}
}
