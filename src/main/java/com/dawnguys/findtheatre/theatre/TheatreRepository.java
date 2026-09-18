package com.dawnguys.findtheatre.theatre;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
public interface TheatreRepository extends JpaRepository<Theatre, Long> {
    List<Theatre> findByName(String name);

    Optional<Theatre> findByKopisId(String kopisId);

    List<Theatre> findByLatitude(Double latItude); // 위도 //

    List<Theatre> findByLongitude(Double longItude); // 경도 //

    List<Theatre> findByTelno(String telNo); // 극장 전화번호 //

    List<Theatre> findByLatitudeBetweenAndLongitudeBetween(Double swLat, Double neLat, Double swLng, Double neLng); // 사각형 화면 좌표 //
    
}
