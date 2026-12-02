package com.pragma.loans.infrastructure.rest.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AddressDto(
        @NotBlank @Size(max = 255) String line,
        @Size(max = 100) String city,
        @Size(max = 100) String country) {
}
