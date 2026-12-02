package com.pragma.loans.infrastructure.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Solo lectura desde este servicio: los agentes se administran en otro sistema. */
@Entity
@Table(name = "agent")
public class AgentEntity {

    @Id
    private Long id;

    @Column(name = "employee_code", nullable = false, length = 30)
    private String employeeCode;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(name = "branch_id")
    private Long branchId;

    protected AgentEntity() {
    }

    public Long getId() {
        return id;
    }

    public String getEmployeeCode() {
        return employeeCode;
    }

    public String getFullName() {
        return fullName;
    }

    public Long getBranchId() {
        return branchId;
    }
}
