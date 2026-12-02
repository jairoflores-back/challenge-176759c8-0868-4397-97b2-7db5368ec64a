package com.pragma.loans.infrastructure.repositories;

import com.pragma.loans.infrastructure.entities.CityEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface JpaCityRepository extends JpaRepository<CityEntity, Long> {

    Optional<CityEntity> findByCountryIdAndName(Long countryId, String name);
}
