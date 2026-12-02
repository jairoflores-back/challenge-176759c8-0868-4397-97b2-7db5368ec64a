package com.pragma.loans.infrastructure.adapters;

import com.pragma.loans.domain.exception.ResourceNotFoundException;
import com.pragma.loans.domain.model.Address;
import com.pragma.loans.domain.model.Customer;
import com.pragma.loans.domain.model.DocumentType;
import com.pragma.loans.domain.model.EmploymentType;
import com.pragma.loans.domain.model.FinancialProfile;
import com.pragma.loans.domain.ports.CustomerRepositoryPort;
import com.pragma.loans.infrastructure.entities.CityEntity;
import com.pragma.loans.infrastructure.entities.CountryEntity;
import com.pragma.loans.infrastructure.entities.CustomerEntity;
import com.pragma.loans.infrastructure.entities.CustomerFinancialProfileEntity;
import com.pragma.loans.infrastructure.repositories.JpaCityRepository;
import com.pragma.loans.infrastructure.repositories.JpaCountryRepository;
import com.pragma.loans.infrastructure.repositories.JpaCustomerRepository;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class CustomerJpaAdapter implements CustomerRepositoryPort {

    private final JpaCustomerRepository customerRepository;
    private final JpaCountryRepository countryRepository;
    private final JpaCityRepository cityRepository;

    public CustomerJpaAdapter(JpaCustomerRepository customerRepository,
                              JpaCountryRepository countryRepository,
                              JpaCityRepository cityRepository) {
        this.customerRepository = customerRepository;
        this.countryRepository = countryRepository;
        this.cityRepository = cityRepository;
    }

    @Override
    public Customer save(Customer customer) {
        CustomerEntity entity = customer.id() == null
                ? new CustomerEntity()
                : customerRepository.findWithDetailsById(customer.id())
                        .orElseThrow(() -> new ResourceNotFoundException("Cliente", customer.id()));
        if (customer.id() == null) {
            entity.setCreatedAt(customer.createdAt());
        }
        entity.setDocumentType(customer.documentType().name());
        entity.setDocumentNumber(customer.documentNumber());
        entity.setFirstName(customer.firstName());
        entity.setLastName(customer.lastName());
        entity.setEmail(customer.email());
        entity.setPhone(customer.phone());
        Address address = customer.address();
        entity.setAddressLine(address == null ? null : address.line());
        entity.setCity(resolveCity(address));
        applyProfile(entity, customer.financialProfile());
        return toDomain(customerRepository.saveAndFlush(entity));
    }

    @Override
    public Optional<Customer> findById(Long id) {
        return customerRepository.findWithDetailsById(id).map(this::toDomain);
    }

    @Override
    public boolean existsByDocument(DocumentType documentType, String documentNumber) {
        return customerRepository.existsByDocumentTypeAndDocumentNumber(documentType.name(), documentNumber);
    }

    @Override
    public boolean existsByEmailForOtherCustomer(String email, Long excludedCustomerId) {
        return excludedCustomerId == null
                ? customerRepository.existsByEmail(email)
                : customerRepository.existsByEmailAndIdNot(email, excludedCustomerId);
    }

    /** Ciudad y país son catálogos: se reutilizan si existen, se crean si no. */
    private CityEntity resolveCity(Address address) {
        if (address == null || address.city() == null) {
            return null;
        }
        String countryName = address.country().trim();
        String cityName = address.city().trim();
        CountryEntity country = countryRepository.findByName(countryName)
                .orElseGet(() -> countryRepository.save(new CountryEntity(countryName)));
        return cityRepository.findByCountryIdAndName(country.getId(), cityName)
                .orElseGet(() -> cityRepository.save(new CityEntity(country, cityName)));
    }

    private void applyProfile(CustomerEntity entity, FinancialProfile profile) {
        if (profile == null) {
            entity.setFinancialProfile(null);
            return;
        }
        CustomerFinancialProfileEntity target = entity.getFinancialProfile();
        if (target == null) {
            target = new CustomerFinancialProfileEntity();
            target.setCustomer(entity);
            entity.setFinancialProfile(target);
        }
        target.setEmploymentType(profile.employmentType().name());
        target.setCompanyName(profile.companyName());
        target.setJobTitle(profile.jobTitle());
        target.setYearsAtJob(profile.yearsAtJob());
        target.setMonthlyIncome(profile.monthlyIncome());
        target.setMonthlyExpenses(profile.monthlyExpenses());
    }

    private Customer toDomain(CustomerEntity entity) {
        Address address = null;
        if (entity.getAddressLine() != null) {
            CityEntity city = entity.getCity();
            address = new Address(entity.getAddressLine(),
                    city == null ? null : city.getName(),
                    city == null ? null : city.getCountry().getName());
        }
        CustomerFinancialProfileEntity p = entity.getFinancialProfile();
        FinancialProfile profile = p == null ? null : new FinancialProfile(
                EmploymentType.valueOf(p.getEmploymentType()), p.getCompanyName(), p.getJobTitle(),
                p.getYearsAtJob(), p.getMonthlyIncome(), p.getMonthlyExpenses());
        return new Customer(entity.getId(), DocumentType.valueOf(entity.getDocumentType()),
                entity.getDocumentNumber(), entity.getFirstName(), entity.getLastName(), entity.getEmail(),
                entity.getPhone(), address, profile, entity.getCreatedAt());
    }
}
