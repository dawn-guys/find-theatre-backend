package com.dawnguys.findtheatre.theatre;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
public interface TheatreRepository extends JpaRepository<Theatre, Long> {
    List<Theatre> findByName(String name);

    List<Theatre> findByX(double x);

    List<Theatre> findByY(double y);

    List<Theatre> findBystages(int stages);

    List<Theatre> findByPhoneNum(String phonenum);
}
