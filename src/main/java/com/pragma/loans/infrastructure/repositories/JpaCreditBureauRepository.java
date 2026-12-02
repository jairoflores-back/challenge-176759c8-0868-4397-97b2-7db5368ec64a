package com.pragma.loans.infrastructure.repositories;

import com.pragma.loans.infrastructure.entities.CreditBureauEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface JpaCreditBureauRepository extends JpaRepository<CreditBureauEntity, Long> {

    Optional<CreditBureauEntity> findByCode(String code);
}
