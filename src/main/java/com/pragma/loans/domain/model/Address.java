package com.pragma.loans.domain.model;

import java.util.Objects;

/**
 * Dirección del cliente. city y country son nombres de catálogo; en la base
 * de datos el cliente solo guarda city_id y el país se obtiene de la ciudad.
 */
public record Address(String line, String city, String country) {

    public Address {
        Objects.requireNonNull(line, "line");
        if ((city == null) != (country == null)) {
            throw new IllegalArgumentException("Ciudad y país se informan juntos");
        }
    }
}
