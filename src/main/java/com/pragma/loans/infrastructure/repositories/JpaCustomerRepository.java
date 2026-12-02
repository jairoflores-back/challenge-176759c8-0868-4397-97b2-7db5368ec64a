package com.pragma.loans.infrastructure.repositories;

import com.pragma.loans.infrastructure.entities.CustomerEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface JpaCustomerRepository extends JpaRepository<CustomerEntity, Long> {

    /** Una sola consulta para cliente + ciudad + país + perfil (evita N+1). */
    @Query("""
            select c from CustomerEntity c
            left join fetch c.city ci
            left join fetch ci.country
            left join fetch c.financialProfile
            where c.id = :id
            """)
    Optional<CustomerEntity> findWithDetailsById(@Param("id") Long id);

    boolean existsByDocumentTypeAndDocumentNumber(String documentType, String documentNumber);

    boolean existsByEmail(String email);

    boolean existsByEmailAndIdNot(String email, Long id);
}
