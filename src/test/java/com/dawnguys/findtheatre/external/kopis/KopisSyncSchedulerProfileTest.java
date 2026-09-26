package com.dawnguys.findtheatre.external.kopis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.context.ActiveProfiles;

/**
 * 스케줄러가 dev·prod 프로필에서만 등록되는지 실제 앱 컨텍스트로 확인한다. KOPIS는 호출하지 않는다.
 */
class KopisSyncSchedulerProfileTest {

    @Nested
    @SpringBootTest
    @ActiveProfiles({"local", "test"})
    class 로컬_프로필 {

        @Autowired
        private ApplicationContext context;

        @Autowired
        private ScheduledTaskHolder scheduledTaskHolder;

        @Test
        void 스케줄러_빈과_예약된_작업이_없다() {
            assertThat(context.getBeansOfType(KopisSyncScheduler.class)).isEmpty();
            assertThat(scheduledTaskHolder.getScheduledTasks()).isEmpty();
        }
    }

    @Nested
    @SpringBootTest
    @ActiveProfiles({"local", "test", "dev"})
    class dev_프로필 {

        @Autowired
        private ScheduledTaskHolder scheduledTaskHolder;

        @Test
        void 스케줄러가_dev_시각_06시로_등록된다() {
            List<String> cronExpressions = scheduledTaskHolder.getScheduledTasks().stream()
                    .map(scheduledTask -> scheduledTask.getTask())
                    .filter(CronTask.class::isInstance)
                    .map(task -> ((CronTask) task).getExpression())
                    .toList();

            assertThat(cronExpressions).containsExactly("0 0 6 * * *");
        }
    }
}
