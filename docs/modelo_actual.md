# Fase 1 — Análisis del modelo actual

> Entregable: documento con las debilidades, redundancias y anomalías del modelo de datos actual.

## 1. Contexto

El sistema de préstamos registra cada solicitud en **una sola tabla plana**, `loan_application`, de 54 columnas. Esa tabla mezcla datos de siete conceptos distintos:

| Concepto | Columnas en `loan_application` | Actor dueño del dato |
|---|---|---|
| Cliente (identidad y contacto) | `customer_first_name`, `customer_last_name`, `customer_email`, `customer_id_number`, `customer_phone`, `customer_address`, `customer_city`, `customer_country` | Originador |
| Perfil financiero / laboral | `monthly_income`, `monthly_expenses`, `employment_type`, `company_name`, `job_title`, `years_at_job` | Originador |
| Solicitud de préstamo | `loan_amount`, `loan_term_months`, `interest_rate`, `loan_purpose`, `loan_status`, `application_date`, `approval_date`, `disbursement_date` | Originador |
| Resultado antifraude | `fraud_check_status`, `fraud_check_reason`, `fraud_check_score`, `fraud_check_date`, `fraud_check_type` | Motor antifraude |
| Reporte de buró | `credit_score`, `risk_report_status`, `risk_report_score`, `risk_report_date`, `risk_report_details`, `risk_bureau_name` | Buró de riesgos |
| Cartera / pagos | `outstanding_balance`, `last_payment_date`, `next_payment_date`, `payment_history`, `monthly_payment`, `total_payment` | Originador |
| Agente y sucursal | `assigned_agent_id`, `assigned_agent_name`, `assigned_branch` | Operación comercial |

El script con la estructura exacta está en `src/main/resources/db/migration/V1__legacy_loan_application.sql`.

## 2. Dependencias funcionales

La normalización parte de las dependencias funcionales (DF), no de la intuición. Las que se deducen del negocio son:

```
DF1  id                    → todos los atributos de la fila                (clave primaria)
DF2  customer_id_number    → customer_first_name, customer_last_name, customer_email,
                             customer_phone, customer_address, customer_city,
                             monthly_income, monthly_expenses, employment_type,
                             company_name, job_title, years_at_job
DF3  customer_city         → customer_country                            (una ciudad está en un país)
DF4  assigned_agent_id     → assigned_agent_name, assigned_branch
DF5  risk_bureau_name      → (datos del buró: código, nombre comercial)
DF6  (loan_amount, loan_term_months, interest_rate) → monthly_payment, total_payment
DF7  (loan_amount, pagos realizados)                → outstanding_balance
DF8  (disbursement_date, pagos realizados)          → next_payment_date
DF9  risk_report_score     → nivel de riesgo (regla de clasificación)
DF10 customer_id_number    → credit_score   (el score es del cliente, no de la solicitud)
```

## 3. Violaciones de las formas normales

### 3.1 Primera forma normal (1FN): valores atómicos, sin grupos repetitivos

| Violación | Evidencia | Consecuencia |
|---|---|---|
| `payment_history` es una lista dentro de una celda (`2025-02-10:500;2025-03-10:500`) | Atributo multivaluado | No se puede consultar "pagos de marzo" ni sumar pagos con SQL: hay que parsear texto en la aplicación. Con 1.500 solicitudes por segundo eso es inviable. |
| `customer_address` en texto libre que mezcla calle, número y barrio | Atributo compuesto | No se puede validar ni indexar. Es aceptable si el negocio nunca consulta por partes (decisión documentada en Fase 2). |
| Antifraude y buró como **un solo juego de columnas** por solicitud | Grupo repetitivo "aplanado": una solicitud puede tener varias verificaciones en el tiempo, pero solo cabe una | Cada reevaluación **sobrescribe** la anterior y se pierde la historia (ver §4.4). |

### 3.2 Segunda forma normal (2FN): sin dependencias parciales de una clave compuesta

Con la clave subrogada `id`, que es simple, la tabla cumple 2FN **formalmente**: no existe clave compuesta de la cual depender parcialmente.

El problema aparece al identificar la **clave natural** de una solicitud: `(customer_id_number, application_date)`. Respecto de esa clave candidata, todos los atributos de DF2 dependen solo de `customer_id_number`, que es *parte* de la clave. Es una dependencia parcial y una violación de 2FN.

> **Error común:** concluir "como tiene PK `id`, cumple 2FN y no hay nada que hacer". Una clave subrogada no elimina las dependencias funcionales; solo las esconde. La redundancia sigue ahí.

### 3.3 Tercera forma normal (3FN): sin dependencias transitivas

Aquí está la mayor parte del daño. Cada fila contiene cadenas `id → X → Y`:

| Cadena transitiva | Atributos afectados |
|---|---|
| `id → customer_id_number → datos del cliente` (DF2) | 12 columnas de cliente y perfil |
| `id → customer_city → customer_country` (DF3) | `customer_country` |
| `id → assigned_agent_id → nombre del agente, sucursal` (DF4) | `assigned_agent_name`, `assigned_branch` |
| `id → risk_bureau_name → datos del buró` (DF5) | `risk_bureau_name` (texto libre: "DataCredito", "Datacrédito", "DATACREDITO"…) |
| `id → (monto, plazo, tasa) → cuota, total` (DF6) | `monthly_payment`, `total_payment` |
| `id → customer_id_number → credit_score` (DF10) | `credit_score` |
| `id → risk_report_score → nivel de riesgo` (DF9) | `risk_report_status` cuando se usa como categoría |

Además, `outstanding_balance` y `next_payment_date` (DF7 y DF8) son **atributos derivados almacenados**: dependen de otros datos (los pagos) que ni siquiera están en forma consultable.

### 3.4 Forma normal de Boyce-Codd (FNBC)

Hay determinantes que **no son superclave** de la tabla: `customer_id_number`, `assigned_agent_id`, `customer_city` y `risk_bureau_name`. La tabla tampoco está en FNBC.

## 4. Anomalías concretas

### 4.1 Anomalía de inserción
- No se puede registrar un **cliente** sin crearle una solicitud: no hay dónde guardarlo.
- No se puede registrar un **agente**, una **sucursal** o un **buró** sin una solicitud asociada.
- Una **segunda verificación antifraude** de la misma solicitud no cabe.

### 4.2 Anomalía de actualización
- Si un cliente con 5 solicitudes cambia de teléfono, hay que actualizar 5 filas. Si una falla o se omite, el cliente tiene **dos teléfonos "vigentes"**. En los datos de prueba de la migración se reproduce exactamente este caso (`LegacyMigrationIntegrationTest`).
- Renombrar una sucursal implica un `UPDATE` masivo sobre todas las solicitudes del agente, con bloqueo de muchas filas en hora pico.
- Si cambia la tasa de interés de una solicitud y no se recalculan `monthly_payment` y `total_payment`, quedan inconsistentes.
- `outstanding_balance` se actualiza en la misma fila que la solicitud. Dos pagos concurrentes pueden pisarse (*lost update*), porque la tabla no tiene control de versión.

### 4.3 Anomalía de eliminación
- Borrar la única solicitud de un cliente borra al cliente.
- Borrar una solicitud borra el único registro del resultado antifraude y del reporte de buró, información que se necesita para auditoría regulatoria y para entrenar el motor antifraude.

### 4.4 Pérdida de historia
`loan_status`, `fraud_check_*` y `risk_report_*` se sobrescriben. No se puede responder "¿cuándo pasó a APPROVED y por qué?" ni "¿cuántas veces se reevaluó?".

## 5. Problemas de integridad

| Problema | Ejemplo |
|---|---|
| Sin claves foráneas | `assigned_agent_id` puede apuntar a un agente inexistente. |
| Sin unicidad | Dos filas con el mismo `customer_id_number` y emails distintos son "válidas". |
| Sin `CHECK` | `loan_status` acepta cualquier texto (`'APROBADO'`, `'approved'`, `'APPROVED '`). La tasa acepta `15.0000` (¿15 % o 1.500 %?). |
| Texto libre como identificador | `risk_bureau_name` y `assigned_branch` son nombres, no claves. Variaciones de escritura generan "burós" distintos. |
| Tipos sin zona horaria | `TIMESTAMP` sin zona en un sistema que integra actores externos (buró, antifraude). |

## 6. Problemas de rendimiento frente al SLA

Requisito: 1.500 solicitudes/s en pico, 99,9 % de disponibilidad y p99 ≤ 200 ms.

1. **Filas anchas.** Con 54 columnas y textos largos (`payment_history`, `risk_report_details`), caben pocas filas por página. Cualquier lectura trae datos que no usa y las actualizaciones de estado reescriben la tupla completa (en PostgreSQL, `UPDATE` = nueva versión de la fila completa, más trabajo de *VACUUM*).
2. **Contención de escritura.** El originador, el motor antifraude, el buró y el proceso de pagos actualizan **la misma fila**. Las escrituras de distintos actores se serializan entre sí.
3. **Sin índices** para las consultas calientes: por cliente, por estado o por fecha. Las búsquedas son *seq scans* que crecen con el volumen.
4. **Cálculos en la aplicación** sobre `payment_history` (parseo de texto) por cada consulta de saldo.

## 7. Debilidades encontradas en el código base entregado

El repositorio llegó con un intento de normalización en Java que **reproducía varias de estas anomalías** y no compilaba (105 referencias rotas):

| Hallazgo | Por qué es un problema |
|---|---|
| `FraudCheckEntity` guardaba `customer_id` y `customer_email` | Dependencia transitiva `fraud_check.id → loan_id → customer`. Si el cliente cambia de email, la verificación queda con el viejo. |
| `loan.fraud_check_id` **y** `fraud_check.loan_id` | Relación guardada en ambos sentidos. Pueden contradecirse; basta la FK del lado "muchos". |
| `Customer.creditScore` en el cliente **y** `RiskReport.riskScore` | El mismo dato del buró en dos lugares, con fechas distintas. |
| `LoanEntity.monthlyPayment` y `outstandingBalance` persistidos | Atributos derivados. Riesgo de inconsistencia (DF6, DF7). |
| `RiskReport.riskLevel` persistido junto a `riskScore` | Dependencia transitiva `score → nivel`. |
| PK `UUID` aleatorio | Inserciones dispersas en el índice B-tree: más *page splits* y más caché. Aceptable, pero con 1.500 escrituras/s se prefiere `BIGINT` secuencial (decisión en Fase 2). |
| `ddl-auto: validate` sin migraciones versionadas | El esquema no tenía fuente de verdad: nada creaba las tablas que se validaban. |
| `DatabaseConfig` con pool fijo de 200 conexiones y credenciales por defecto en código | 200 conexiones por instancia saturan PostgreSQL al escalar horizontalmente. Las credenciales deben venir del entorno. |

## 8. Errores encontrados en el borrador de diseño previo (`docs/` original)

El borrador de modelo normalizado que venía en el repo tenía errores conceptuales que conviene evitar:

1. **`loan` con `agent_id` y `branch_id` a la vez**, cuando `agent → branch`. Reintroduce la dependencia transitiva `loan.id → agent_id → branch_id` y viola 3FN.
2. Describía la PK de `loan` como "compuesta (id)". Una clave de un solo atributo no es compuesta; el análisis de 2FN se hacía sobre una premisa falsa.
3. **`ON DELETE CASCADE` de cliente → préstamos → pagos.** En un sistema financiero borrar un cliente no debe borrar su historia crediticia. Se cambia la anomalía de eliminación por un borrado masivo silencioso.
4. **Índices duplicados**: `UNIQUE(email)` ya crea un índice y además se creaba `idx_customer_email`. Duplica el costo de escritura sin beneficio.
5. Seguía almacenando `outstanding_balance` y luego escribía una "prueba de consistencia" para detectar cuándo se desincroniza. El síntoma se monitoreaba en vez de eliminar la causa.
6. Mantenía `credit_score` en `customer`.

## 9. Conclusión

El modelo actual **no cumple 1FN, 3FN ni FNBC**. Presenta anomalías de inserción, actualización y eliminación, pierde la historia de decisiones y no tiene integridad declarativa. Además concentra la escritura de tres actores en una fila ancha, lo que choca directamente con el objetivo de 1.500 req/s y 200 ms. La Fase 2 (`docs/modelo_normalizado.md`) propone el modelo que corrige cada uno de estos puntos.
