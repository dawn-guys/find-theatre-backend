package com.dawnguys.findtheatre.theatre;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
public interface TheatreRepository extends JpaRepository<Theatre, Long> {
    List<Theatre> findByName(String name);

    List<Theatre> findByLatitude(double latitude);

    List<Theatre> findByLongitude(double longitude);

    List<Theatre> findByTelno(String telno);
}
