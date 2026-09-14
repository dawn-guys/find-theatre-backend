package com.dawnguys.findtheatre.theatre;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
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

    private String name;

    private double x;

    private double y;

    private String phonenum;

    public Theatre(String name, double x, double y, String phonenum) {
        this.name = name;
        this.x = x;
        this.y = y;
        this.phonenum = phonenum;
    }
}
