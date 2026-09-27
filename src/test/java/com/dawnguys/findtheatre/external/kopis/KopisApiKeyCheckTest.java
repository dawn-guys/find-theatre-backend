package com.dawnguys.findtheatre.external.kopis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceItem;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.client.ResourceAccessException;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class KopisApiKeyCheckTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 27);

    @Mock
    private KopisClient kopisClient;

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    void 키가_없거나_비어_있으면_KOPIS를_부르지_않고_시작을_실패시킨다(String apiKey) {
        // given
        KopisApiKeyCheck check = check(apiKey);

        // when & then
        assertThatThrownBy(() -> check.check(TODAY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("KOPIS_API_KEY");
        verifyNoInteractions(kopisClient);
    }

    @Test
    void KOPIS가_키_오류를_돌려주면_시작을_실패시키고_코드와_메시지를_남긴다() {
        // given
        when(kopisClient.fetchPerformances(any(), any(), any(Integer.class), any(Integer.class), any()))
                .thenThrow(new KopisApiErrorException("공연목록", "02", "SERVICE KEY IS NOT REGISTERED ERROR"));

        // when & then
        assertThatThrownBy(() -> check("invalid-key").check(TODAY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("returncode=02")
                .hasMessageContaining("SERVICE KEY IS NOT REGISTERED ERROR")
                .hasCauseInstanceOf(KopisApiErrorException.class);
    }

    @Test
    void KOPIS_호출이_실패하면_경고만_남기고_시작을_계속한다(CapturedOutput output) {
        // given: 네트워크 오류·시간 초과·차단은 키 문제가 아니다.
        when(kopisClient.fetchPerformances(any(), any(), any(Integer.class), any(Integer.class), any()))
                .thenThrow(new ResourceAccessException("Read timed out"));

        // when & then: 재시도하지 않는다(스로틀을 거치지 않음).
        assertThatCode(() -> check("valid-key").check(TODAY)).doesNotThrowAnyException();
        verify(kopisClient).fetchPerformances(TODAY, TODAY, 1, 1, null);
        assertThat(output.getOut().lines().filter(line -> line.contains("키를 확인하지 못했습니다")))
                .singleElement()
                .satisfies(line -> assertThat(line).contains("WARN").contains("Read timed out"));
    }

    @Test
    void 정상_응답이면_오늘_하루치_첫_페이지를_한_번만_부르고_시작을_계속한다(CapturedOutput output) {
        // given
        when(kopisClient.fetchPerformances(any(), any(), any(Integer.class), any(Integer.class), any()))
                .thenReturn(List.of(new KopisPerformanceItem()));

        // when & then
        assertThatCode(() -> check("valid-key").check(TODAY)).doesNotThrowAnyException();
        verify(kopisClient).fetchPerformances(TODAY, TODAY, 1, 1, null);
        assertThat(output.getOut()).contains("KOPIS 키 확인 완료");
    }

    @Test
    void 데이터가_없는_날이어도_키는_유효하므로_시작을_계속한다() {
        // given: 04(NODATA)는 KopisClient가 빈 목록으로 바꾼다.
        when(kopisClient.fetchPerformances(any(), any(), any(Integer.class), any(Integer.class), any()))
                .thenReturn(List.of());

        // when & then
        assertThatCode(() -> check("valid-key").check(TODAY)).doesNotThrowAnyException();
    }

    private KopisApiKeyCheck check(String apiKey) {
        return new KopisApiKeyCheck(kopisClient, new KopisProperties("http://kopis.example", apiKey));
    }
}
