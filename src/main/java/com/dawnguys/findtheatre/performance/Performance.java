package com.dawnguys.findtheatre.performance;

import com.dawnguys.findtheatre.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Performance extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    private String ageLimit;

    private String runtime;

    private String synopsis;

    private String genre;

    private Boolean forChildren;

    @Builder
    public Performance(String name, String ageLimit, String runtime, String synopsis, String genre,
            Boolean forChildren) {
        this.name = name;
        this.ageLimit = ageLimit;
        this.runtime = runtime;
        this.synopsis = synopsis;
        this.genre = genre;
        this.forChildren = forChildren;
    }
}
