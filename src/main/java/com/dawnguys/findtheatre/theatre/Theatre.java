package com.dawnguys.findtheatre.theatre;

import org.hibernate.annotations.BatchSize;
import com.dawnguys.findtheatre.common.BaseEntity;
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
@BatchSize(size = 20)
public class Theatre extends BaseEntity {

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

    @Column(columnDefinition = "TEXT") // KOPIS의 극장 웹사이트는 직접 입력한 주소라 길이를 예측할 수 없다.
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

    /**
     * mt10id/name만으로 최소 생성된 극장에, 공연시설 API에서 얻은 상세 정보를 채워 넣는다.
     */
    public void updateFacilityDetails(String sido, String gugun, String address, Double latitude, Double longitude,
            String telno, String websiteUrl) {
        this.sido = sido;
        this.gugun = gugun;
        this.address = address;
        this.latitude = latitude;
        this.longitude = longitude;
        this.telno = telno;
        this.websiteUrl = websiteUrl;
    }
}
