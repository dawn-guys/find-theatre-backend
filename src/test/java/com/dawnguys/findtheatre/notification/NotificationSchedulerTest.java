package com.dawnguys.findtheatre.notification;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.scheduling.TaskScheduler;

class NotificationSchedulerTest {

	@ParameterizedTest
	@CsvSource({
			"09:59:59, false",
			"10:00:00, true",
			"21:59:59, true",
			"22:00:00, false"
	})
	void S13_2_한국_표준시_10시부터_22시_전까지만_보충_생성을_예약한다(String kstTime, boolean expected) {
		Instant now = LocalDate.of(2026, 12, 20).atTime(LocalTime.parse(kstTime)).toInstant(ZoneOffset.ofHours(9));
		Clock clock = Clock.fixed(now, ZoneOffset.UTC);
		ReminderGenerator reminderGenerator = mock(ReminderGenerator.class);
		TaskScheduler taskScheduler = mock(TaskScheduler.class);
		NotificationScheduler scheduler = new NotificationScheduler(reminderGenerator, mock(NotificationCleanupService.class),
				clock, taskScheduler);

		scheduler.scheduleCatchUpOnStartup();

		verifyNoInteractions(reminderGenerator);
		if (expected) {
			ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
			verify(taskScheduler).schedule(task.capture(), eq(now));
			task.getValue().run();
			verify(reminderGenerator).generate();
		} else {
			verifyNoInteractions(taskScheduler);
		}
	}
}
