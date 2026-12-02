package com.pragma.loans.infrastructure.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "risk_report")
public class RiskReportEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bureau_id", nullable = false)
    private CreditBureauEntity bureau;

    @Column(name = "source_reference", nullable = false, length = 60)
    private String sourceReference;

    @Column(name = "score", nullable = false)
    private int score;

    @Column(name = "details", length = 2000)
    private String details;

    @Column(name = "reported_at", nullable = false)
    private Instant reportedAt;

    protected RiskReportEntity() {
    }

    public RiskReportEntity(Long customerId, CreditBureauEntity bureau, String sourceReference, int score,
                            String details, Instant reportedAt) {
        this.customerId = customerId;
        this.bureau = bureau;
        this.sourceReference = sourceReference;
        this.score = score;
        this.details = details;
        this.reportedAt = reportedAt;
    }

    public Long getId() {
        return id;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public CreditBureauEntity getBureau() {
        return bureau;
    }

    public String getSourceReference() {
        return sourceReference;
    }

    public int getScore() {
        return score;
    }

    public String getDetails() {
        return details;
    }

    public Instant getReportedAt() {
        return reportedAt;
    }
}
