# Respuestas a las dimensiones evaluadas

Respuestas breves con referencia a dónde se demuestra cada punto en la solución.

## ¿Qué es la normalización de datos y por qué es importante en un sistema de gestión de préstamos?

Es organizar las tablas para que **cada hecho se guarde una sola vez, en la tabla cuya clave lo determina**. El método es partir de las dependencias funcionales y descomponer hasta eliminar dependencias parciales (2FN) y transitivas (3FN/FNBC).

En préstamos importa porque los datos son **financieros y auditables**. Un cliente con dos teléfonos "vigentes", un saldo que no coincide con sus pagos o un resultado antifraude sobrescrito son errores operativos y regulatorios, no solo de estilo. Ver Fase 1, §4: anomalías concretas del modelo legacy.

## ¿Cómo se aplica la normalización en el diseño de un modelo de datos?

1. Listar las dependencias funcionales del negocio (Fase 1, §2).
2. Identificar las claves candidatas, incluidas las naturales (documento del cliente, código del buró), no solo la PK subrogada.
3. Descomponer: grupos repetitivos → tablas hijas (1FN); atributos que dependen de parte de la clave → su propia entidad (2FN); cadenas `A → B → C` → tabla para `B` (3FN).
4. Declarar cada clave candidata como `UNIQUE` (FNBC) y cada relación como FK.
5. Decidir conscientemente qué **no** almacenar (derivados) y dónde, con medición, conviene desnormalizar.

El modelo resultante está en la Fase 2 (diagrama ER y paso a paso en §3) y en `V2__normalized_schema.sql`.

## ¿Cuáles son las formas normales y cómo se aplican en la práctica?

| Forma | Regla | Aplicación en este sistema |
|---|---|---|
| 1FN | Valores atómicos, sin grupos repetitivos | `payment_history` (texto) → tabla `payment`; verificaciones sobrescritas → `fraud_check` y `risk_report` con N filas |
| 2FN | Sin dependencias parciales de una clave compuesta | Los datos del cliente dependían de `customer_id_number`, parte de la clave natural de la solicitud → tabla `customer` |
| 3FN | Sin dependencias transitivas | `agente → sucursal`, `ciudad → país`, `buró → nombre`, `score → nivel`, `(monto, plazo, tasa) → cuota` |
| FNBC | Todo determinante es superclave | `email`, `(tipo, documento)`, `employee_code`, `code` declarados UNIQUE |

La demostración práctica son las pruebas de `NormalizedSchemaIntegrationTest`: un cambio de email o de nombre de sucursal toca **una fila** y se refleja en todas las solicitudes.

## ¿Cuáles son los errores comunes al normalizar un modelo de datos y cómo se pueden evitar?

Detallados en la Fase 2, §7. Los más relevantes, todos presentes en el código o el borrador original:

- **Creer que una PK subrogada resuelve 2FN/3FN.** Se evita analizando dependencias funcionales y claves naturales.
- **Mover columnas a otra tabla pero seguir copiando datos del padre** (`fraud_check.customer_email`). Las tablas hijas solo deben llevar la FK.
- **Guardar la relación en ambos sentidos** (`loan.fraud_check_id` y `fraud_check.loan_id`). Una sola FK, en el lado N.
- **Almacenar derivados "por rendimiento" sin medir.** Se midió: el saldo calculado cuesta 0,04 ms.
- **`ON DELETE CASCADE` indiscriminado.** RESTRICT por defecto; CASCADE solo dentro de un agregado.
- **Integridad solo en el código.** FK, UNIQUE y CHECK en la base de datos.
- **Sobre-normalizar** lo que el negocio nunca consulta por partes (la dirección por componentes).
- **Migrar descartando datos inválidos en silencio.** Migración fail-fast con pre-validación y reconciliación.

## ¿Qué decisiones clave se deben tomar al diseñar un modelo de datos normalizado?

Detalladas con sus trade-offs en la Fase 2, §6:

1. **Qué derivar y qué almacenar** (cuota, saldo, nivel de riesgo): derivar, salvo evidencia medida de lo contrario.
2. **Dónde vive cada dato que cambia en el tiempo**: el score del buró va en `risk_report` con fecha, no en `customer`.
3. **Hechos históricos vs. derivados**: ¿la sucursal del préstamo es la del agente hoy, o la de originación? Es una pregunta de negocio, no técnica.
4. **Tipo de clave**: `BIGINT` secuencial vs. UUID, por su impacto en los índices a 1.500 escrituras/s.
5. **Política de borrado**: RESTRICT, CASCADE o anonimización.
6. **Integridad entre tablas**: la FK compuesta que impide usar el reporte de buró de otro cliente.
7. **Índices**: uno por consulta caliente y por FK; ni más ni menos.
8. **Concurrencia**: bloqueo optimista (`version`) y pesimista (`FOR UPDATE`) donde el saldo se calcula.
9. **Estrategia de migración**: expand/contract, idempotente, fail-fast, con reconciliación.
10. **Cuándo desnormalizar**: solo en modelos de lectura (vistas materializadas, réplicas), con medición, nunca en la tabla transaccional.
