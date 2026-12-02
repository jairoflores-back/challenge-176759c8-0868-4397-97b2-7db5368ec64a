package com.pragma.loans.infrastructure.repositories;

import com.pragma.loans.infrastructure.entities.AgentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaAgentRepository extends JpaRepository<AgentEntity, Long> {
}
