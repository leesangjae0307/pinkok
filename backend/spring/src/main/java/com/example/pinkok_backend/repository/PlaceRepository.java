package com.example.pinkok_backend.repository;

import com.example.pinkok_backend.entity.Place;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PlaceRepository extends JpaRepository<Place, Long> {

    Optional<Place> findByKakaoPlaceId(String kakaoPlaceId);

    Optional<Place> findByGooglePlaceId(String googlePlaceId);

}
