package com.dawnguys.findtheatre.theatre;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TheatreRepository extends JpaRepository<Theatre, Long> {
    List<Theatre> findByName(String name);

    Optional<Theatre> findByKopisId(String kopisId);

    List<Theatre> findByTelno(String telNo); // 극장 전화번호 //

    List<Theatre> findByLatitudeBetweenAndLongitudeBetween(Double swLat, Double neLat, Double swLng, Double neLng); // 사각형  화면 좌표
                                                                                                                    
    @Query("""
        SELECT t FROM Theatre t
        WHERE UPPER(function('REPLACE', t.name, ' ', '')) LIKE UPPER(CONCAT('%', :keyword, '%')) ESCAPE '\\'
        """)
    List<Theatre> findByNameContainingIgnoreCase(@Param("keyword") String keyword); //지도 검색//

    @Query("""
        SELECT t FROM Theatre t
        WHERE UPPER(t.sido) LIKE UPPER(CONCAT('%', :sidoKeyword, '%')) ESCAPE '\\'
            OR UPPER(t.gugun) LIKE UPPER(CONCAT('%', :gugunKeyword, '%')) ESCAPE '\\'
        """)
    List<Theatre> findBySidoContainingOrGugunContaining(
        @Param ("sidoKeyword") String sidoKeyword, 
        @Param ("gugunKeyword") String gugunKeyword);
                                                                                                                    

    // 실제로 극장이 존재하는 시/도-구/군 조합만 중복 없이 가져온다.
    // 검색 필터에 쓸 목록으로, 데이터가 없는 지역은 애초에 노출되지 않는다.
    @Query("select distinct t.sido as sido, t.gugun as gugun from Theatre t where t.sido is not null order by t.sido, t.gugun")
    List<SidoGugun> findDistinctSidoGugun();

    interface SidoGugun {
        String getSido();

        String getGugun();
    }
    // 화면 안에서 극장들을 사용자 위치기준 가장 가까운 순으로 정렬
    @Query(value = """
            SELECT * FROM theatres t
            WHERE t.latitude BETWEEN :swLat AND :neLat
            AND t.longitude BETWEEN :swLng AND :neLng
            ORDER BY ST_Distance(
                ST_MakePoint(t.longitude, t.latitude)::geography,
                ST_MakePoint(:lng, :lat)::geography)
            """, nativeQuery = true)
    List<Theatre> findByBoundsOrderByDistance(
        @Param("swLat") double swLat, @Param("neLat") double neLat,
        @Param("swLng") double swLng, @Param("neLng") double neLng,
        @Param("lat") double lat, @Param("lng") double lng
    );
    // 검색된 극장id목록을 사용자 위치기준 가장 가까운 순으로 정렬
    @Query(value = """
            SELECT * FROM theatres t
            WHERE t.id in :ids
            ORDER BY ST_Distance(
                ST_MakePoint(t.longitude, t.latitude)::geography,
                ST_MakePoint(:lng, :lat)::geography
                )
            """, nativeQuery = true)
    List<Theatre> findByIdInOrderByDistance(
        @Param("ids") List<Long> ids,
        @Param("lat") double lat, @Param("lng") double lng
    );
}