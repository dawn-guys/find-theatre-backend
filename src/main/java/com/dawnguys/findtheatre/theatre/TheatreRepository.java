package com.dawnguys.findtheatre.theatre;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
public interface TheatreRepository extends JpaRepository<Theatre, Long> {
    List<Theatre> findByName(String name);

    Optional<Theatre> findByKopisId(String kopisId);

    List<Theatre> findByLatitude(double latitude);

    List<Theatre> findByLongitude(double longitude);

    List<Theatre> findByTelno(String telno);
}
