package com.pragma.loans.infrastructure.adapters;

import com.pragma.loans.domain.model.Customer;
import com.pragma.loans.domain.model.RiskReport;
import com.pragma.loans.domain.ports.CreditBureauPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.UUID;

/**
 * Simula la consulta al buró de riesgos. Devuelve un score determinista por
 * documento para que el comportamiento sea reproducible en ambientes sin
 * acceso al buró real; el adaptador real (HTTP) implementaría el mismo puerto.
 */
@Component
public class SimulatedCreditBureauAdapter implements CreditBureauPort {

    private static final int MIN_SCORE = 300;
    private static final int SCORE_RANGE = 551;

    private final String bureauCode;
    private final Clock clock;

    public SimulatedCreditBureauAdapter(@Value("${loans.credit-bureau.code:DATACREDITO}") String bureauCode,
                                        Clock clock) {
        this.bureauCode = bureauCode;
        this.clock = clock;
    }

    @Override
    public RiskReport requestReport(Customer customer) {
        String key = customer.documentType().name() + ":" + customer.documentNumber();
        int score = MIN_SCORE + Math.floorMod(key.hashCode(), SCORE_RANGE);
        return new RiskReport(null, customer.id(), bureauCode, UUID.randomUUID().toString(), score,
                "Consulta simulada para " + key, clock.instant());
    }
}
