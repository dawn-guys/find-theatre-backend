package com.dawnguys.findtheatre.external.kopis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.ListedCounts;
import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.SliceCounts;
import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.Status;
import com.dawnguys.findtheatre.notification.ReminderGenerator;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 스케줄러와 시작 시 키 확인이 dev·prod 프로필에서만 등록되는지 실제 앱 컨텍스트로 확인한다.
 * dev 컨텍스트는 실제로 예약 작업이 등록되고 시작할 때 키 확인이 실행되므로, KOPIS를 호출하지 않도록
 * 동기화 서비스와 KOPIS 클라이언트를 mock으로 바꾼다. 키 확인은 빈 키면 시작을 실패시키므로 테스트용 키를 둔다.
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

        @Test
        void 시작_시_키_확인_빈이_없다() {
            assertThat(context.getBeansOfType(KopisApiKeyCheck.class)).isEmpty();
        }
    }

    @Nested
    @SpringBootTest(properties = "kopis.api-key=test-key")
    @ActiveProfiles({"local", "test", "dev"})
    class dev_프로필 {

        @MockitoBean
        private KopisPerformanceSyncService kopisPerformanceSyncService;

        @MockitoBean
        private KopisClient kopisClient;

        // dev에서는 앱 준비 시 보충 실행이 예약될 수 있으므로 실제 알림 생성을 막는다.
        @MockitoBean
        private ReminderGenerator reminderGenerator;

        @Autowired
        private KopisApiKeyCheck kopisApiKeyCheck;

        @Autowired
        private ScheduledTaskHolder scheduledTaskHolder;

        @Autowired
        private KopisSyncScheduler scheduler;

        @BeforeEach
        void setUp() {
            when(kopisPerformanceSyncService.sync(any())).thenReturn(new KopisSyncResult(Status.SUCCESS, 0, 0, 0, 0,
                    new ListedCounts(0, 0, 0, 0, true), new SliceCounts(0, 0, 0, 0), List.of(), null, null));
        }

        @Test
        void 스케줄러가_dev_시각_06시로_등록된다() {
            List<String> cronExpressions = scheduledTaskHolder.getScheduledTasks().stream()
                    .map(scheduledTask -> scheduledTask.getTask())
                    .filter(CronTask.class::isInstance)
                    .map(CronTask.class::cast)
                    // Spring이 실행 객체를 감싸므로 원본 메서드 이름을 담은 작업 문자열로 고른다.
                    .filter(task -> task.toString().startsWith(KopisSyncScheduler.class.getName() + "."))
                    .map(CronTask::getExpression)
                    .toList();

            assertThat(cronExpressions).containsExactly("0 0 6 * * *");
        }

        @Test
        void 예약된_스케줄러는_실제_동기화_서비스가_아닌_mock을_쓴다() {
            // 작업을 실행하지 않고 주입된 의존성만 확인한다(mock 연결이 잘못됐을 때 테스트가 KOPIS를 호출하지 않도록).
            Object injected = ReflectionTestUtils.getField(scheduler, "kopisPerformanceSyncService");

            assertThat(Mockito.mockingDetails(injected).isMock()).isTrue();
        }

        @Test
        void 시작_시_키_확인_빈이_있고_실제_KOPIS_클라이언트가_아닌_mock을_쓴다() {
            Object injected = ReflectionTestUtils.getField(kopisApiKeyCheck, "kopisClient");

            assertThat(Mockito.mockingDetails(injected).isMock()).isTrue();
        }
    }
}
