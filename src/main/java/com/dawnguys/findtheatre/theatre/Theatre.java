package com.dawnguys.findtheatre.theatre;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "theatres")
public class Theatre {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "kopis_id", nullable = false, unique = true)
    private String kopisId;

    private String name;

    private String sido;

    private String gugun;

    private String address;

    private Double latitude;

    private Double longitude;

    private String telno;

    private String websiteUrl;

    @Builder
    public Theatre(String kopisId, String name, String sido, String gugun, String address, Double latitude,
            Double longitude, String telno, String websiteUrl) {
        this.kopisId = kopisId;
        this.name = name;
        this.sido = sido;
        this.gugun = gugun;
        this.address = address;
        this.latitude = latitude;
        this.longitude = longitude;
        this.telno = telno;
        this.websiteUrl = websiteUrl;
    }
}
