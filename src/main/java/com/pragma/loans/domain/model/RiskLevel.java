package com.pragma.loans.domain.model;

public enum RiskLevel {
    LOW, MEDIUM, HIGH;

    /** Regla única de clasificación: por eso el nivel no se persiste. */
    public static RiskLevel fromScore(int score) {
        if (score >= 700) {
            return LOW;
        }
        if (score >= 600) {
            return MEDIUM;
        }
        return HIGH;
    }
}
