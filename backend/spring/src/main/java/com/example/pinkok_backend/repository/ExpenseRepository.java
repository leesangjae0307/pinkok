package com.example.pinkok_backend.repository;

import com.example.pinkok_backend.entity.Expense;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    @Query("""
            select distinct e from Expense e
            join fetch e.payer
            left join fetch e.itineraryItem
            left join fetch e.shares s
            left join fetch s.user
            where e.trip.id = :tripId
            order by e.createdAt asc, e.id asc
            """)
    List<Expense> findAllOfTrip(@Param("tripId") Long tripId);

    /** 이 핀에서 쓴 지출 (핀을 지울 때 '그 외' 지출로 돌리려고 읽는다) */
    List<Expense> findAllByItineraryItem_Id(Long itineraryItemId);
}
