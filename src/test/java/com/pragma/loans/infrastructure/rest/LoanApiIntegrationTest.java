package com.pragma.loans.infrastructure.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pragma.loans.domain.model.Customer;
import com.pragma.loans.domain.model.RiskReport;
import com.pragma.loans.domain.ports.CreditBureauPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Flujo completo originador -> buró -> antifraude -> desembolso -> pagos, sobre el esquema real. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class LoanApiIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private CreditBureauPort creditBureau;

    @BeforeEach
    void bureauReturnsGoodScore() {
        when(creditBureau.requestReport(any())).thenAnswer(inv -> {
            Customer c = inv.getArgument(0);
            return new RiskReport(null, c.id(), "DATACREDITO", UUID.randomUUID().toString(), 760, "ok", Instant.now());
        });
    }

    private String customerJson(String document, String email) {
        return """
                {
                  "documentType": "CC",
                  "documentNumber": "%s",
                  "firstName": "Ana",
                  "lastName": "Martínez",
                  "email": "%s",
                  "phone": "3001234567",
                  "address": {"line": "Calle 10 # 20-30", "city": "Bogotá", "country": "Colombia"},
                  "financialProfile": {
                    "employmentType": "EMPLOYED",
                    "companyName": "Pragma",
                    "jobTitle": "Backend Developer",
                    "yearsAtJob": 4,
                    "monthlyIncome": 10000000,
                    "monthlyExpenses": 4000000
                  }
                }
                """.formatted(document, email);
    }

    private long createCustomer(String document, String email) throws Exception {
        String body = mvc.perform(post("/customers").contentType(MediaType.APPLICATION_JSON)
                        .content(customerJson(document, email)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    private long applyForLoan(long customerId, String principal) throws Exception {
        String body = mvc.perform(post("/loans").contentType(MediaType.APPLICATION_JSON).content("""
                        {"customerId": %d, "principalAmount": %s, "termMonths": 24,
                         "annualInterestRate": 0.1800, "purpose": "Vehículo"}
                        """.formatted(customerId, principal)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    private JsonNode read(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    @Test
    void fullLifecycleWithDerivedValues() throws Exception {
        long customerId = createCustomer("1032456789", "ana.martinez@correo.com");
        long loanId = applyForLoan(customerId, "20000000");

        JsonNode evaluated = read(mvc.perform(post("/loans/{id}/evaluation", loanId)).andExpect(status().isOk()));
        assertThat(evaluated.at("/loan/status").asText()).isEqualTo("APPROVED");
        assertThat(evaluated.at("/riskReport/riskLevel").asText()).isEqualTo("LOW");
        assertThat(evaluated.at("/fraudCheck/result").asText()).isEqualTo("APPROVED");

        mvc.perform(post("/loans/{id}/disbursement", loanId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISBURSED"));

        BigDecimal installment = new BigDecimal(evaluated.get("monthlyInstallment").asText());
        JsonNode paid = read(mvc.perform(post("/loans/{id}/payments", loanId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": " + installment.toPlainString() + "}")).andExpect(status().isOk()));
        // interés del primer mes: 20.000.000 x 1,5% = 300.000; el resto amortiza capital
        BigDecimal expected = new BigDecimal("20000000").subtract(installment.subtract(new BigDecimal("300000.00")));
        assertThat(new BigDecimal(paid.get("outstandingPrincipal").asText())).isEqualByComparingTo(expected);

        // El saldo NO está almacenado: coincide con el derivado de la tabla payment
        BigDecimal derived = jdbc.queryForObject("""
                SELECT l.principal_amount - COALESCE(SUM(p.principal_portion), 0)
                FROM loan l LEFT JOIN payment p ON p.loan_id = l.id AND p.status = 'COMPLETED'
                WHERE l.id = ? GROUP BY l.principal_amount
                """, BigDecimal.class, loanId);
        assertThat(derived).isEqualByComparingTo(expected);

        mvc.perform(get("/loans/{id}/status-history", loanId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].toStatus").value("PENDING"))
                .andExpect(jsonPath("$[1].toStatus").value("APPROVED"))
                .andExpect(jsonPath("$[2].toStatus").value("DISBURSED"));
    }

    @Test
    void secondApplicationReusesBureauReport() throws Exception {
        long customerId = createCustomer("1032456790", "reuso@correo.com");
        long first = applyForLoan(customerId, "5000000");
        long second = applyForLoan(customerId, "3000000");

        JsonNode a = read(mvc.perform(post("/loans/{id}/evaluation", first)).andExpect(status().isOk()));
        JsonNode b = read(mvc.perform(post("/loans/{id}/evaluation", second)).andExpect(status().isOk()));

        verify(creditBureau, times(1)).requestReport(any());
        assertThat(a.at("/riskReport/id").asLong()).isEqualTo(b.at("/riskReport/id").asLong());
        mvc.perform(get("/loans").param("customerId", String.valueOf(customerId)))
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void disposableEmailIsRejectedByFraudEngine() throws Exception {
        long customerId = createCustomer("1032456791", "alguien@mailinator.com");
        long loanId = applyForLoan(customerId, "5000000");

        mvc.perform(post("/loans/{id}/evaluation", loanId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loan.status").value("REJECTED"))
                .andExpect(jsonPath("$.fraudCheck.fraudType").value("DISPOSABLE_EMAIL"));
    }

    @Test
    void duplicateCustomerReturnsConflict() throws Exception {
        createCustomer("1032456792", "dup@correo.com");
        mvc.perform(post("/customers").contentType(MediaType.APPLICATION_JSON)
                        .content(customerJson("1032456792", "otro@correo.com")))
                .andExpect(status().isConflict());
        mvc.perform(post("/customers").contentType(MediaType.APPLICATION_JSON)
                        .content(customerJson("1032456793", "DUP@correo.com")))
                .andExpect(status().isConflict());
    }

    @Test
    void contactUpdateTouchesOneRowAndReusesCityCatalog() throws Exception {
        long id = createCustomer("1032456794", "contacto@correo.com");
        createCustomer("1032456795", "vecino@correo.com");

        mvc.perform(put("/customers/{id}/contact", id).contentType(MediaType.APPLICATION_JSON).content("""
                        {"email": "nuevo@correo.com", "phone": "3110000000",
                         "address": {"line": "Carrera 7 # 1-1", "city": "Bogotá", "country": "Colombia"}}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("nuevo@correo.com"))
                .andExpect(jsonPath("$.address.city").value("Bogotá"));

        Integer cities = jdbc.queryForObject("SELECT COUNT(*) FROM city WHERE name = 'Bogotá'", Integer.class);
        assertThat(cities).isEqualTo(1);
    }

    @Test
    void invalidRequestsAreRejected() throws Exception {
        mvc.perform(post("/loans").contentType(MediaType.APPLICATION_JSON).content("""
                        {"customerId": 1, "principalAmount": -10, "termMonths": 0, "annualInterestRate": 1.5}
                        """))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/loans").contentType(MediaType.APPLICATION_JSON).content("""
                        {"customerId": 999999, "principalAmount": 1000, "termMonths": 12, "annualInterestRate": 0.1}
                        """))
                .andExpect(status().isNotFound());
        mvc.perform(post("/loans/{id}/disbursement", 999999)).andExpect(status().isNotFound());
    }

    @Test
    void paymentOnNonDisbursedLoanIsUnprocessable() throws Exception {
        long loanId = applyForLoan(createCustomer("1032456796", "pago@correo.com"), "1000000");
        mvc.perform(post("/loans/{id}/payments", loanId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 1000}"))
                .andExpect(status().isUnprocessableEntity());
    }
}
