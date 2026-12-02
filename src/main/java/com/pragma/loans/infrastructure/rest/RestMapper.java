package com.pragma.loans.infrastructure.rest;

import com.pragma.loans.application.usecase.ApplyForLoanCommand;
import com.pragma.loans.application.usecase.LoanDetails;
import com.pragma.loans.application.usecase.RegisterCustomerCommand;
import com.pragma.loans.domain.model.Address;
import com.pragma.loans.domain.model.Customer;
import com.pragma.loans.domain.model.FinancialProfile;
import com.pragma.loans.domain.model.FraudCheck;
import com.pragma.loans.domain.model.Loan;
import com.pragma.loans.domain.model.LoanStatusChange;
import com.pragma.loans.domain.model.RiskReport;
import com.pragma.loans.infrastructure.rest.dto.AddressDto;
import com.pragma.loans.infrastructure.rest.dto.CustomerRequest;
import com.pragma.loans.infrastructure.rest.dto.CustomerResponse;
import com.pragma.loans.infrastructure.rest.dto.FinancialProfileDto;
import com.pragma.loans.infrastructure.rest.dto.LoanDetailsResponse;
import com.pragma.loans.infrastructure.rest.dto.LoanRequest;
import com.pragma.loans.infrastructure.rest.dto.LoanResponse;
import com.pragma.loans.infrastructure.rest.dto.StatusChangeResponse;

/** Traducción entre DTOs HTTP y el modelo de dominio. */
final class RestMapper {

    private RestMapper() {
    }

    static RegisterCustomerCommand toCommand(CustomerRequest request) {
        return new RegisterCustomerCommand(request.documentType(), request.documentNumber(), request.firstName(),
                request.lastName(), request.email(), request.phone(), toAddress(request.address()),
                toProfile(request.financialProfile()));
    }

    static ApplyForLoanCommand toCommand(LoanRequest request) {
        return new ApplyForLoanCommand(request.customerId(), request.agentId(), request.principalAmount(),
                request.termMonths(), request.annualInterestRate(), request.purpose());
    }

    static Address toAddress(AddressDto dto) {
        return dto == null ? null : new Address(dto.line(), dto.city(), dto.country());
    }

    static FinancialProfile toProfile(FinancialProfileDto dto) {
        return dto == null ? null : new FinancialProfile(dto.employmentType(), dto.companyName(), dto.jobTitle(),
                dto.yearsAtJob(), dto.monthlyIncome(), dto.monthlyExpenses());
    }

    static CustomerResponse toResponse(Customer c) {
        Address a = c.address();
        FinancialProfile p = c.financialProfile();
        return new CustomerResponse(c.id(), c.documentType(), c.documentNumber(), c.firstName(), c.lastName(),
                c.email(), c.phone(),
                a == null ? null : new AddressDto(a.line(), a.city(), a.country()),
                p == null ? null : new FinancialProfileDto(p.employmentType(), p.companyName(), p.jobTitle(),
                        p.yearsAtJob(), p.monthlyIncome(), p.monthlyExpenses()),
                c.createdAt());
    }

    static LoanResponse toResponse(Loan l) {
        return new LoanResponse(l.id(), l.customerId(), l.agentId(), l.riskReportId(), l.principalAmount(),
                l.termMonths(), l.annualInterestRate(), l.purpose(), l.status(), l.applicationDate(),
                l.approvalDate(), l.disbursementDate());
    }

    static LoanDetailsResponse toResponse(LoanDetails d) {
        FraudCheck f = d.latestFraudCheck();
        RiskReport r = d.riskReport();
        return new LoanDetailsResponse(toResponse(d.loan()), d.monthlyInstallment(), d.loan().totalPayable(),
                d.outstandingPrincipal(),
                f == null ? null : new LoanDetailsResponse.FraudCheckView(f.result(), f.score(), f.fraudType(),
                        f.reason(), f.checkedAt()),
                r == null ? null : new LoanDetailsResponse.RiskReportView(r.id(), r.bureauCode(), r.score(),
                        r.riskLevel(), r.reportedAt()));
    }

    static StatusChangeResponse toResponse(LoanStatusChange c) {
        return new StatusChangeResponse(c.fromStatus(), c.toStatus(), c.reason(), c.changedAt());
    }
}
