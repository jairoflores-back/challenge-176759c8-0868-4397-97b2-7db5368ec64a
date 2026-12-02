package com.pragma.loans.infrastructure.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "fraud_check")
public class FraudCheckEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "loan_id", nullable = false)
    private Long loanId;

    @Column(name = "result", nullable = false, length = 20)
    private String result;

    @Column(name = "score", nullable = false)
    private int score;

    @Column(name = "fraud_type", nullable = false, length = 50)
    private String fraudType;

    @Column(name = "reason", length = 500)
    private String reason;

    @Column(name = "checked_at", nullable = false)
    private Instant checkedAt;

    protected FraudCheckEntity() {
    }

    public FraudCheckEntity(Long loanId, String result, int score, String fraudType, String reason, Instant checkedAt) {
        this.loanId = loanId;
        this.result = result;
        this.score = score;
        this.fraudType = fraudType;
        this.reason = reason;
        this.checkedAt = checkedAt;
    }

    public Long getId() {
        return id;
    }

    public Long getLoanId() {
        return loanId;
    }

    public String getResult() {
        return result;
    }

    public int getScore() {
        return score;
    }

    public String getFraudType() {
        return fraudType;
    }

    public String getReason() {
        return reason;
    }

    public Instant getCheckedAt() {
        return checkedAt;
    }
}
