package com.dawnguys.findtheatre.theatre;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity 
@Table (name = "theatres")
public class Theatre {
    @Id 
    @GeneratedValue (strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private double x;
    private double y;
    private int stages;
    private String phonenum;

    public Theatre(String name, double x, double y, int stages, String phonenum) {
        this.name = name;
        this.x = x;
        this.y = y;
        this.stages = stages;
        this.phonenum = phonenum;
    }

    protected Theatre() {
    }

    public void setId(Long id) {
        this.id = id;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setX(double x) {
        this.x = x;
    }

    public void setY(double y) {
        this.y = y;
    }

    public void setStages(int stages) {
        this.stages = stages;
    }

    public void setPhonenum(String phonenum) {
        this.phonenum = phonenum;
    }


    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public int getStages() {
        return stages;
    }

    public String getPhonenum() {
        return phonenum;
    }

}
