package com.dawnguys.findtheatre.performance;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@EqualsAndHashCode // 값 타입이라 이름·URL이 같으면 같은 예매처다(Performance.updateFrom의 변경 여부 비교에 사용).
@Embeddable
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TicketingSite {

    private String name;

    @Column(columnDefinition = "TEXT") // 예매처 URL은 쿼리 문자열이 붙어 255자를 넘기도 한다(예: PF300163, 322자).
    private String url;

    @Builder
    public TicketingSite(String name, String url) {
        this.name = name;
        this.url = url;
    }
}
