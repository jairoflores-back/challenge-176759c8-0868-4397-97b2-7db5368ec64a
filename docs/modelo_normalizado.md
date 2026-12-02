# Fase 2 — Diseño del modelo normalizado

> Entregable: modelo de datos normalizado documentado con entidades, relaciones y atributos.
>
> Implementación: `src/main/resources/db/migration/V2__normalized_schema.sql` (DDL completo con comentarios), V3 (catálogos) y V4 (migración desde el legacy).

## 1. Objetivo

Llevar `loan_application` a un esquema en **3FN y FNBC** que:

1. Guarde cada hecho **una sola vez**, en la tabla cuya clave lo determina.
2. Haga cumplir la integridad **en la base de datos** (FK, UNIQUE, CHECK), no solo en el código.
3. Conserve la **historia** de decisiones: estados, verificaciones antifraude y reportes de buró.
4. Sostenga 1.500 solicitudes/s con p99 ≤ 200 ms. Las decisiones donde normalizar y rendir compiten están explícitas en §6.

## 2. Diagrama Entidad-Relación

```mermaid
erDiagram
    COUNTRY ||--o{ CITY : "contiene"
    CITY |o--o{ CUSTOMER : "reside en"
    CITY |o--o{ BRANCH : "ubica"
    CUSTOMER ||--o| CUSTOMER_FINANCIAL_PROFILE : "tiene"
    CUSTOMER ||--o{ LOAN : "solicita"
    CUSTOMER ||--o{ RISK_REPORT : "es evaluado en"
    CREDIT_BUREAU ||--o{ RISK_REPORT : "emite"
    RISK_REPORT |o--o{ LOAN : "sustenta decisión de"
    BRANCH |o--o{ AGENT : "agrupa"
    AGENT |o--o{ LOAN : "gestiona"
    LOAN ||--o{ LOAN_STATUS_HISTORY : "registra"
    LOAN ||--o{ FRAUD_CHECK : "es verificado en"
    LOAN ||--o{ PAYMENT : "recibe"

    COUNTRY { bigint id PK
              varchar name UK }
    CITY { bigint id PK
           bigint country_id FK
           varchar name "UK(country_id,name)" }
    CUSTOMER { bigint id PK
               varchar document_type "UK(document_type,document_number)"
               varchar document_number
               varchar first_name
               varchar last_name
               varchar email UK
               varchar phone
               varchar address_line
               bigint city_id FK
               timestamptz created_at
               timestamptz updated_at
               bigint version }
    CUSTOMER_FINANCIAL_PROFILE { bigint customer_id PK,FK
                                 varchar employment_type
                                 varchar company_name
                                 varchar job_title
                                 int years_at_job
                                 numeric monthly_income
                                 numeric monthly_expenses
                                 timestamptz updated_at }
    BRANCH { bigint id PK
             varchar code UK
             varchar name
             bigint city_id FK }
    AGENT { bigint id PK
            varchar employee_code UK
            varchar full_name
            bigint branch_id FK }
    CREDIT_BUREAU { bigint id PK
                    varchar code UK
                    varchar name }
    RISK_REPORT { bigint id PK
                  bigint customer_id FK
                  bigint bureau_id FK
                  varchar source_reference "UK(bureau_id,source_reference)"
                  int score
                  varchar details
                  timestamptz reported_at }
    LOAN { bigint id PK
           bigint customer_id FK
           bigint agent_id FK
           bigint risk_report_id "FK(risk_report_id,customer_id)"
           numeric principal_amount
           int term_months
           numeric annual_interest_rate
           varchar purpose
           varchar status
           timestamptz application_date
           timestamptz approval_date
           timestamptz disbursement_date
           bigint legacy_application_id UK
           bigint version }
    LOAN_STATUS_HISTORY { bigint id PK
                          bigint loan_id FK
                          varchar from_status
                          varchar to_status
                          varchar reason
                          timestamptz changed_at }
    FRAUD_CHECK { bigint id PK
                  bigint loan_id FK
                  varchar result
                  int score
                  varchar fraud_type
                  varchar reason
                  timestamptz checked_at }
    PAYMENT { bigint id PK
              bigint loan_id FK
              numeric principal_portion
              numeric interest_portion
              date payment_date
              varchar payment_type
              varchar status }
```

### Cardinalidades clave

| Relación | Cardinalidad | Justificación |
|---|---|---|
| customer — loan | 1 : N | Un cliente tiene muchas solicitudes; su información se guarda una vez. |
| loan — fraud_check | 1 : N | Una solicitud puede reevaluarse. La última es la vigente y las anteriores son historia. |
| customer — risk_report | 1 : N | El reporte del buró describe **al cliente** en una fecha, no a una solicitud. |
| risk_report — loan | 1 : N (opcional) | Un mismo reporte vigente sustenta varias solicitudes (reutilización, §6.4). |
| agent — loan, branch — agent | 1 : N | La sucursal del préstamo se obtiene **a través del agente**. |
| customer — customer_financial_profile | 1 : 0..1 | Clave primaria compartida: `customer_id` es PK y FK a la vez. |

## 3. Del modelo plano al normalizado, paso a paso

### Paso 1 — 1FN: atomicidad y grupos repetitivos
| Problema (Fase 1) | Solución |
|---|---|
| `payment_history` multivaluado | Tabla **`payment`**: una fila por pago, con valores atómicos. |
| Un solo juego de columnas `fraud_check_*` / `risk_report_*` por solicitud | Tablas **`fraud_check`** y **`risk_report`**: N filas en el tiempo. |
| Estado sobrescrito | Tabla **`loan_status_history`**: una fila por transición. |

### Paso 2 — 2FN: dependencias parciales de la clave natural
Respecto de la clave natural `(customer_id_number, application_date)`, los datos del cliente dependían solo de `customer_id_number`. Se separan en **`customer`**, con clave natural `(document_type, document_number)`. `loan` conserva solo `customer_id` como FK.

### Paso 3 — 3FN: dependencias transitivas
| Cadena transitiva | Tabla que la rompe |
|---|---|
| `loan → customer_id_number → datos del cliente` | `customer` |
| `customer → city → country` | `city`, `country` |
| `loan → agent_id → nombre, sucursal` | `agent`, `branch` |
| `risk_report → bureau_name → datos del buró` | `credit_bureau` |
| `customer → credit_score` (dato del buró) | `risk_report.score` (con fecha) |
| `(monto, plazo, tasa) → cuota, total` | **No se almacena**: `Loan.monthlyInstallment()` / `totalPayable()` |
| `pagos → outstanding_balance` | **No se almacena**: `principal − SUM(payment.principal_portion)` |
| `score → nivel de riesgo` | **No se almacena**: `RiskLevel.fromScore(score)` |
| `principal_portion + interest_portion → monto` | **No se almacena**: `Payment.amount()` |

### Paso 4 — FNBC
En cada tabla, **todo determinante es superclave**:

| Tabla | Claves candidatas | ¿Algún otro determinante? |
|---|---|---|
| customer | `id`, `(document_type, document_number)`, `email` | No. Todas declaradas UNIQUE. |
| city | `id`, `(country_id, name)` | No |
| branch | `id`, `code` | No |
| agent | `id`, `employee_code` | No |
| credit_bureau | `id`, `code` | No |
| risk_report | `id`, `(bureau_id, source_reference)` | No |
| loan | `id`, `legacy_application_id` (si no es nulo) | No |
| demás tablas | `id` | No |

> Tener varias claves candidatas **no** viola FNBC (es un error común del borrador previo). Lo que la viola es un determinante que no sea superclave. Por eso todas las claves alternativas se declaran `UNIQUE`.

## 4. Diccionario de datos

Las restricciones exactas están en el DDL de V2. Resumen por tabla:

| Tabla | Atributos (además de PK) | Restricciones relevantes |
|---|---|---|
| **country** | name | UNIQUE(name) |
| **city** | country_id, name | FK country, UNIQUE(country_id, name) |
| **customer** | document_type, document_number, first_name, last_name, email, phone, address_line, city_id, created_at, updated_at, version | UNIQUE(document_type, document_number), UNIQUE(email), CHECK tipo de documento ∈ {CC, CE, NIT, PAS, TI}, FK city |
| **customer_financial_profile** | employment_type, company_name, job_title, years_at_job, monthly_income, monthly_expenses, updated_at | PK = FK customer **ON DELETE CASCADE**, CHECK montos ≥ 0, CHECK tipo de empleo |
| **branch** | code, name, city_id | UNIQUE(code), FK city |
| **agent** | employee_code, full_name, branch_id | UNIQUE(employee_code), FK branch |
| **credit_bureau** | code, name | UNIQUE(code) |
| **risk_report** | customer_id, bureau_id, source_reference, score, details, reported_at | FK customer, FK bureau, UNIQUE(bureau_id, source_reference), CHECK score 300–850 |
| **loan** | customer_id, agent_id, risk_report_id, principal_amount, term_months, annual_interest_rate, purpose, status, application/approval/disbursement_date, legacy_application_id, created_at, updated_at, version | FK customer, FK agent, **FK compuesta (risk_report_id, customer_id)**, CHECK monto > 0, plazo 1–360, 0 ≤ tasa < 1, estado ∈ ciclo de vida |
| **loan_status_history** | loan_id, from_status, to_status, reason, changed_at | FK loan |
| **fraud_check** | loan_id, result, score, fraud_type, reason, checked_at | FK loan, CHECK resultado ∈ {APPROVED, REJECTED, MANUAL_REVIEW}, score 0–100 |
| **payment** | loan_id, principal_portion, interest_portion, payment_date, payment_type, status, created_at | FK loan, CHECK porciones ≥ 0 y suma > 0, tipo y estado enumerados |

### Índices (solo los que sirven a consultas reales)

| Índice | Consulta que atiende |
|---|---|
| `idx_loan_customer_date (customer_id, application_date)` | Préstamos de un cliente ordenados por fecha. También cubre la búsqueda por `customer_id` sola (prefijo). |
| `idx_loan_status_date (status, application_date)` | Bandeja de pendientes por antigüedad. |
| `idx_loan_agent`, `idx_loan_risk_report`, `idx_agent_branch`, `idx_customer_city` | FKs: evitan *seq scans* en joins y en los chequeos de borrado RESTRICT. |
| `idx_risk_report_customer_date (customer_id, reported_at)` | Último reporte vigente del cliente (reutilización). |
| `idx_fraud_check_loan_date (loan_id, checked_at)` | Última verificación de una solicitud. |
| `idx_fraud_check_result_date (result, checked_at)` | Cola de revisión manual y análisis de fraude. |
| `idx_payment_loan_status (loan_id, status)` | Saldo derivado: `SUM(principal_portion)`. |
| `idx_payment_date` | Reportes de recaudo por periodo. |
| `idx_status_history_loan (loan_id, changed_at)` | Línea de tiempo de una solicitud. |

No se crean índices sobre columnas UNIQUE (ya tienen el suyo) ni sobre columnas que no se filtran.

## 5. Responsabilidad de cada actor sobre los datos

| Actor | Escribe en | Lee de |
|---|---|---|
| Originador de créditos (este servicio) | customer, customer_financial_profile, loan, loan_status_history, payment | todo |
| Motor antifraude | fraud_check (vía `FraudEnginePort`) | loan, customer, risk_report |
| Buró de riesgos | risk_report (vía `CreditBureauPort`) | customer |

Cada actor escribe en **su propia tabla**. Con el modelo plano los tres actualizaban la misma fila y competían por su lock. Ahora el antifraude y el buró **insertan** filas nuevas, y la única fila compartida es `loan`, que solo se toca para cambiar de estado.

## 6. Decisiones de diseño y sus trade-offs

### 6.1 No almacenar valores derivados (cuota, total, saldo, nivel de riesgo)
- **Decisión:** se calculan al consultar.
- **Por qué:** guardarlos crea dependencias transitivas y obliga a mantenerlos sincronizados. El borrador anterior llegó a escribir una "prueba de consistencia" para detectar cuándo se desincronizaban.
- **Costo:** el saldo requiere `SUM` sobre `payment`. Con `idx_payment_loan_status` cuesta **0,04 ms** con 800.000 pagos (ver Fase 3). Un préstamo de 360 cuotas suma como máximo 360 filas.
- **Cuándo revisarla:** si un reporte masivo necesita el saldo de millones de préstamos, se construye una **vista materializada o una réplica de lectura**: desnormalización controlada en un sistema de lectura, nunca en la tabla transaccional.

### 6.2 La sucursal se deriva del agente (`loan` no tiene `branch_id`)
- **Decisión:** `loan → agent → branch`.
- **Costo:** si un agente cambia de sucursal, sus préstamos históricos "se mudan" en los reportes.
- **Alternativa válida:** si negocio necesita la *sucursal de originación* como hecho histórico, ese dato **sí depende del préstamo** (no del agente) y se agregaría como `loan.origination_branch_id`. No sería redundancia, porque es un hecho distinto. Esa pregunta se le hace al negocio antes de agregar la columna.

### 6.3 `credit_score` sale de `customer` y vive en `risk_report`
El score es una **medición en el tiempo** de un tercero. Guardarlo en el cliente pierde la fecha y la fuente, y duplica el dato del reporte.

### 6.4 `risk_report` pertenece al cliente, no a la solicitud
- Permite **reutilizar** un reporte vigente (30 días) entre solicitudes del mismo cliente. Eso evita llamadas al buró, que tienen costo y latencia, y protege el SLA de 200 ms.
- `loan.risk_report_id` registra **qué reporte sustentó la decisión** (trazabilidad regulatoria).
- La **FK compuesta** `(risk_report_id, customer_id) → risk_report(id, customer_id)` impide que una solicitud use el reporte de otro cliente. Es una regla de negocio que la base de datos garantiza sin triggers.

### 6.5 Claves `BIGINT` identity en lugar de `UUID`
Las claves secuenciales mantienen los índices B-tree compactos e insertan siempre al final. Con UUID v4 aleatorio las inserciones se dispersan por todo el índice (más *page splits* y más memoria) a 1.500 escrituras/s. Si se necesitan IDs no adivinables en la API pública, se agrega una columna `public_id UUID UNIQUE` (o UUID v7, que es ordenable).

### 6.6 Borrado `RESTRICT` por defecto; `CASCADE` solo dentro del agregado
- Cliente → préstamos → pagos usa **RESTRICT**: la historia financiera no se borra por accidente (resuelve la anomalía de eliminación).
- `customer_financial_profile` usa **CASCADE** porque no tiene sentido sin su cliente.
- Para "eliminar" clientes por solicitud de habeas data se **anonimiza**; no se ejecuta `DELETE`.

### 6.7 Separar `customer_financial_profile` (1:1)
No lo exige la normalización: sus atributos dependen de `customer_id`. Se separa porque es **opcional**, cambia a otro ritmo, es **información sensible** con permisos distintos y evita filas anchas con muchos nulos. Es una decisión de diseño, no de forma normal, y se documenta como tal.

### 6.8 `address_line` como texto
Se mantiene atómico a nivel de negocio: nunca se consulta por "número de calle". Sí se normaliza `city` y `country`, porque esos se filtran y agrupan. Normalizar más allá de lo que el negocio consulta es sobreingeniería.

### 6.9 Concurrencia
- `loan.version` y `customer.version` dan **bloqueo optimista** (`@Version`).
- Pagos y evaluaciones usan `SELECT … FOR UPDATE` sobre la fila del préstamo. Dos pagos simultáneos no pueden sobrepagar, porque el saldo se calcula dentro del lock.
- Las restricciones UNIQUE son la defensa final ante registros concurrentes del mismo cliente; la API responde 409.

### 6.10 Migraciones versionadas (Flyway) y convivencia con el legacy
- V1 legacy (en producción se marca con `baseline`), V2 esquema, V3 catálogos, V4 migración de datos.
- V4 es **idempotente**: se puede re-ejecutar durante el *cutover*.
- V4 es **fail-fast**: si un dato legacy viola un CHECK, la migración se detiene en vez de adivinar.
- `loan_application` **no se borra** en esta versión. Queda de solo lectura hasta validar la migración en producción, y se elimina en una migración posterior (patrón *expand / contract*).
- `payment_history` no tiene formato confiable. Se conserva en el legacy y el capital ya pagado se registra como un único pago `LEGACY_ADJUSTMENT`, de modo que el saldo derivado coincide con `outstanding_balance`. Esto está verificado por una prueba.

## 7. Errores comunes evitados

| Error común | Cómo se evitó |
|---|---|
| Creer que una PK subrogada garantiza 2FN y 3FN | El análisis se hizo con dependencias funcionales y claves naturales (Fase 1, §2). |
| "Normalizar" moviendo columnas a otra tabla, pero copiando datos del padre (`fraud_check.customer_email`) | Las tablas hijas solo guardan la FK. |
| Guardar la relación en ambos sentidos (`loan.fraud_check_id` + `fraud_check.loan_id`) | Una sola FK, del lado N. |
| Almacenar derivados "por rendimiento" sin medir | Se midió: el cálculo cuesta menos de 1 ms (Fase 3). |
| `ON DELETE CASCADE` en todo | RESTRICT por defecto, CASCADE solo en el agregado. |
| Índices duplicados o en todas las columnas | Un índice por consulta caliente o por FK; los UNIQUE no se duplican. |
| Integridad solo en el código | FK, UNIQUE y CHECK en la base. El código valida para dar mensajes claros; la base garantiza. |
| Sobre-normalizar (dirección por componentes, tabla para cada enumerado) | CHECK para enumerados estables; tablas solo para catálogos con atributos propios (buró, sucursal). |
| Migrar descartando silenciosamente datos inválidos | Migración fail-fast con consultas de pre-validación (Fase 3, §5). |

## 8. Cómo encaja en el código (arquitectura hexagonal)

```
domain/model        Customer, Loan, Payment, FraudCheck, RiskReport…  (reglas y derivados)
domain/ports        CustomerRepositoryPort, LoanRepositoryPort, FraudEnginePort, CreditBureauPort…
application/usecase CustomerUseCase, LoanUseCase                     (orquestan actores y transacciones)
infrastructure/
  entities          una entidad JPA por tabla normalizada
  repositories      Spring Data (consultas que usan los índices de §4)
  adapters          implementan los puertos (JPA, motor antifraude por reglas, buró simulado)
  rest              CustomerController, LoanController, GlobalExceptionHandler
```

Hibernate corre con `ddl-auto: validate`: el esquema lo define Flyway y Hibernate solo verifica que cada entidad coincida con su tabla. Si alguien desnormaliza una entidad sin migración, la aplicación no arranca.
