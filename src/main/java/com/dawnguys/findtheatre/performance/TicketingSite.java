package com.dawnguys.findtheatre.performance;

import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Embeddable
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TicketingSite {

    private String name;

    private String url;

    @Builder
    public TicketingSite(String name, String url) {
        this.name = name;
        this.url = url;
    }
}
