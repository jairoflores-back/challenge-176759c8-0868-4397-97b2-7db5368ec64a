# Fase 3 — Implementación y validación

> Entregable: base de datos con el modelo normalizado implementado y pruebas de validación documentadas.

## 1. Qué se implementó

| Pieza | Ubicación |
|---|---|
| Esquema legacy (punto de partida) | `src/main/resources/db/migration/V1__legacy_loan_application.sql` |
| Esquema normalizado: 13 tablas, FKs, UNIQUE, CHECK, índices | `V2__normalized_schema.sql` |
| Catálogo de burós | `V3__reference_data.sql` |
| Migración de datos legacy → normalizado (idempotente, fail-fast) | `V4__migrate_legacy_data.sql` |
| Servicio Spring Boot hexagonal sobre el nuevo modelo | `src/main/java/com/pragma/loans/**` |
| Pre-validación y reconciliación de la migración | `scripts/migration/*.sql` |
| Carga de volumen y consultas calientes | `scripts/perf/*.sql` |
| PostgreSQL local | `docker-compose.yml` |

## 2. Cómo ejecutar

```bash
# Compilar (verificación del reto)
mvn clean compile

# Todas las pruebas. Sin Docker corren sobre H2 en modo PostgreSQL;
# con Docker también se ejecuta PostgresContainerTest sobre PostgreSQL 16 real.
mvn test

# Levantar el servicio con PostgreSQL local (Flyway crea el esquema al arrancar)
docker compose up -d
mvn spring-boot:run
```

Endpoints (prefijo `/api`):

| Método | Ruta | Uso |
|---|---|---|
| POST | `/customers` | Registrar cliente (409 si el documento o email ya existen) |
| GET | `/customers/{id}` | Consultar cliente |
| PUT | `/customers/{id}/contact` | Actualizar contacto (toca **una** fila) |
| POST | `/loans` | Radicar solicitud |
| GET | `/loans/{id}` | Detalle con cuota, total y saldo **derivados** |
| GET | `/loans?customerId=` / `?status=` | Búsquedas indexadas |
| POST | `/loans/{id}/evaluation` | Buró (o reutiliza reporte vigente) → antifraude → decisión |
| POST | `/loans/{id}/disbursement` | Desembolso |
| POST | `/loans/{id}/payments` | Pago (interés primero, luego capital) |
| GET | `/loans/{id}/status-history` | Línea de tiempo de estados |

## 3. Resultado de las pruebas automatizadas

Ejecución local (`mvn test`, JDK 21, Docker Desktop activo):

| Suite | Pruebas | Resultado | Qué valida |
|---|---|---|---|
| `LoanTest` | 8 | ✅ | Cuota francesa, derivados, transiciones de estado, invariantes del dominio |
| `LoanUseCaseTest` | 9 | ✅ | Reutilización del reporte del buró, decisiones (fraude, riesgo, capacidad de pago), imputación interés/capital, sobrepago, cierre PAID_OFF |
| `NormalizedSchemaIntegrationTest` | 12 | ✅ | Formas normales, integridad y anomalías **directamente en SQL** (detalle en §4) |
| `LegacyMigrationIntegrationTest` | 5 | ✅ | Deduplicación, "gana la fila más reciente", saldo derivado = saldo legacy, idempotencia |
| `LoanApiIntegrationTest` | 7 | ✅ | Ciclo completo HTTP sobre el esquema real, conflictos 409, validaciones 400/404/422 |
| `PostgresContainerTest` | 4 | ✅ | Flyway V1–V4 en **PostgreSQL 16**, Hibernate `validate`, uso de índice, migración legacy, FKs |
| **Total** | **45** | **45 ✅, 0 fallos** | |

> Sin Docker, `PostgresContainerTest` se marca como *skipped* (`disabledWithoutDocker = true`) y las otras 41 pruebas siguen corriendo sobre H2.

## 4. Matriz de validación: anomalía o forma normal → prueba

| # | Qué se valida | Cómo | Resultado esperado | Obtenido |
|---|---|---|---|---|
| 1 | Integridad referencial | INSERT de pago con `loan_id` inexistente | Error FK | ✅ `DataIntegrityViolationException` (H2 y PostgreSQL) |
| 2 | Unicidad de email | Dos clientes con el mismo email | Error UNIQUE | ✅ |
| 3 | Clave natural del cliente | Dos clientes con el mismo (tipo, documento) | Error UNIQUE | ✅ |
| 4 | Dominio de datos | Monto negativo, estado `'APROBADO'`, tasa `15.0` | Error CHECK | ✅ los tres rechazados |
| 5 | **1FN** | 3 pagos de un préstamo | 3 filas atómicas; saldo por `SUM` = 7.637,98 | ✅ |
| 6 | **2FN/3FN**, anomalía de actualización | Cliente con 2 préstamos; cambio de email | 1 fila de cliente; `UPDATE` de 1 fila visible en ambos préstamos | ✅ |
| 7 | **3FN** (agente → sucursal) | Renombrar sucursal con 2 préstamos | 1 fila actualizada; ambos préstamos ven el nombre nuevo | ✅ |
| 8 | **3FN**, sin derivados | `information_schema` de `loan` | Sin columnas de cliente, sucursal, cuota, saldo, historial | ✅ |
| 9 | Anomalía de eliminación | DELETE de cliente con préstamos | Error (RESTRICT) | ✅ |
| 10 | Agregado cliente | DELETE de cliente sin préstamos | Perfil financiero borrado en cascada | ✅ |
| 11 | Consistencia entre tablas | Préstamo de B apuntando al reporte de buró de A | Error FK compuesta | ✅ |
| 12 | Relaciones opcionales | Préstamo sin agente + LEFT JOIN | Una fila con agente NULL | ✅ |
| 13 | Migración: deduplicación | 3 filas legacy (2 del mismo cliente, mismo agente) | 2 clientes, 1 agente, 1 sucursal, 3 préstamos | ✅ |
| 14 | Migración: anomalía de actualización legacy | Teléfono distinto en 2 filas | Queda el de la fila más reciente | ✅ |
| 15 | Migración: saldo | `outstanding_balance` legacy vs saldo derivado | Iguales | ✅ |
| 16 | Migración: idempotencia | Ejecutar V4 dos veces | Mismos conteos | ✅ |
| 17 | Reutilización del buró | 2 solicitudes del mismo cliente | 1 sola llamada al buró, mismo `risk_report_id` | ✅ |
| 18 | Saldo nunca almacenado | Pago vía API vs `SUM` en SQL | Iguales | ✅ |
| 19 | Historial | Aprobación y desembolso | 3 filas: PENDING → APPROVED → DISBURSED | ✅ |
| 20 | Concurrencia | Pago / evaluación | `SELECT … FOR UPDATE` en la fila del préstamo (plan verificado en Q8) | ✅ |

## 5. Validación de la migración con datos reales

Flujo recomendado para producción. Se ejercitó completo contra PostgreSQL 16 el 2026-12-02:

1. **Pre-validación** (`scripts/migration/prevalidacion_legacy.sql`): cada consulta debe devolver 0 filas.
   En la prueba se cargó una fila con estado `'APROBADO'` y tasa `5.0000`. La pre-validación la detectó (consultas 3 y 4) y además reportó el cliente con 2 teléfonos distintos (consulta 2, informativa).
2. **Fail-fast:** ejecutar V4 sin corregir falla con `violates check constraint "ck_loan_rate"`. No se migra ningún dato inválido. Con Flyway en PostgreSQL la migración corre en **una transacción**: todo o nada.
3. Se corrigió el dato en origen y V4 terminó sin errores.
4. **Reconciliación** (`scripts/migration/reconciliacion_post_migracion.sql`):

| Chequeo | Resultado |
|---|---|
| Filas legacy sin migrar | 0 |
| Documentos distintos legacy vs clientes migrados | 2 = 2 |
| Diferencia de montos totales | 0,00 |
| Préstamos con saldo derivado ≠ saldo legacy | 0 |
| Verificaciones antifraude legacy vs migradas | 2 = 2 |

## 6. Validación de rendimiento (SLA: 1.500 req/s, p99 ≤ 200 ms)

### 6.1 Volumen de prueba
PostgreSQL 16 (Docker Desktop, 12 vCPU, 16 GB), datos generados con `scripts/perf/seed_volume.sql`:

| customer | loan | payment | fraud_check | risk_report |
|---|---|---|---|---|
| 200.000 | 600.000 | 800.004 | 600.000 | 200.000 |

### 6.2 Consultas calientes (`scripts/perf/hot_queries.sql`, `EXPLAIN ANALYZE`)

| Consulta | Plan | Tiempo de ejecución |
|---|---|---|
| Q1 Préstamos de un cliente | Index Scan Backward `idx_loan_customer_date` | **0,150 ms** |
| Q2 Cliente + ciudad + país + perfil (4 tablas) | Index Scan por PK en cada tabla | **0,149 ms** |
| Q3 Saldo derivado (`SUM` de pagos) | Index Scan `idx_payment_loan_status` | **0,041 ms** |
| Q4 Último reporte de buró del cliente | Index Scan Backward `idx_risk_report_customer_date` | **0,193 ms** |
| Q5 Última verificación antifraude | Index Scan Backward `idx_fraud_check_loan_date` | **0,056 ms** |
| Q6 Bandeja de pendientes (100) | Index Scan `idx_loan_status_date` | **0,527 ms** |
| Q7 Vista completa (6 tablas: loan, customer, risk_report, agent, branch, fraud_check) | Index Scan en todas | **0,247 ms** |
| Q8 `SELECT … FOR UPDATE` del préstamo | Index Scan `loan_pkey` | **0,054 ms** |

Ninguna consulta usa *Seq Scan* sobre tablas grandes. El único es `city`, con 50 filas, donde el planificador lo elige correctamente. Normalizar agregó joins, pero todos van por índice y el costo total queda por debajo de 1 ms.

### 6.3 Throughput de la transacción de evaluación (`scripts/perf/pgbench_evaluate.sql`)

La transacción reproduce `POST /loans/{id}/evaluation`: lock del préstamo, lectura de cliente y perfil, lectura del reporte vigente, INSERT en `fraud_check`, UPDATE de `loan`, INSERT en el historial y cálculo del saldo.

```
pgbench -n -c 30 -j 4 -T 20 -f pgbench_evaluate.sql
number of clients: 30
number of transactions actually processed: 42542
number of failed transactions: 0 (0.000%)
latency average = 14.112 ms
tps = 2125.806341
```

**≈ 2.126 evaluaciones por segundo** con 30 conexiones: 42 % por encima del pico requerido de 1.500, sin fallos, con 14 ms de latencia media en la base de datos. Queda un margen de unos 185 ms dentro del presupuesto de 200 ms para red, aplicación y servicios externos.

El dimensionamiento del pool en `application.yml` (`maximum-pool-size: 30`) sale de la Ley de Little: 1.500 tx/s × ~0,014 s ≈ 21 conexiones ocupadas en promedio, más margen para picos.

> **Límites de esta medición:** es un PostgreSQL local en Docker con datos sintéticos y sin réplica. Mide la capacidad del **modelo de datos**, no la del sistema completo. La latencia del buró y del motor antifraude reales no está incluida; esa latencia es la razón para reutilizar el reporte del buró (§6.4 de la Fase 2). Antes de producción corresponde una prueba de carga extremo a extremo (p. ej. Gatling o k6 contra la API) en un ambiente con la infraestructura objetivo.

## 7. Diferencias H2 vs PostgreSQL y cómo se cubren

| Aspecto | Riesgo | Mitigación |
|---|---|---|
| H2 no es PostgreSQL | Una migración que pasa en H2 podría fallar en PostgreSQL | El SQL de V1–V4 usa solo sintaxis común (IDENTITY, CHECK, window functions, `LEFT`, `CAST`). `PostgresContainerTest` ejecuta las mismas migraciones en PostgreSQL 16, y V1–V4 se aplicaron con `psql` en la prueba de volumen. |
| Orden de nulos en `ORDER BY … DESC` | La migración elige "la fila más reciente" | H2 corre con `DEFAULT_NULL_ORDERING=HIGH`, igual que PostgreSQL. |
| Planes de ejecución | H2 no sirve para medir rendimiento | El rendimiento se midió solo en PostgreSQL (§6). |

## 8. Conclusión

El modelo normalizado:
- **elimina** las anomalías de inserción, actualización y eliminación (pruebas 5–12);
- **garantiza la integridad en la base de datos**, incluida la regla de negocio entre tablas "el reporte de buró debe ser del mismo cliente" (prueba 11);
- **conserva la historia** de estados, verificaciones y reportes;
- **migra los datos legacy** de forma verificable, idempotente y fail-fast;
- **cumple el objetivo de rendimiento** del modelo de datos: < 1 ms por consulta caliente y ≈ 2.100 evaluaciones por segundo en un entorno local.
