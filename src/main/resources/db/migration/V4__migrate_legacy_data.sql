-- =====================================================================
-- V4: Migración de datos loan_application (legacy) -> modelo normalizado.
--
-- * Idempotente: cada INSERT usa NOT EXISTS, se puede re-ejecutar sin
--   duplicar (útil para cargas incrementales durante el cutover).
-- * Fail-fast: si un dato legacy viola un CHECK (estado desconocido, tasa
--   fuera de rango, score inválido) la migración falla y se corrige el
--   dato en origen; no se "adivina". Las consultas de pre-validación están
--   en docs/validacion.md.
-- * Cuando el mismo cliente aparece en varias filas con datos distintos
--   (la anomalía de actualización), gana la fila con updated_at más
--   reciente.
-- * loan_application NO se elimina: queda como archivo de solo lectura
--   hasta que termine la convivencia (ver docs/modelo_normalizado.md).
-- =====================================================================

-- 1. Países
INSERT INTO country (name)
SELECT DISTINCT TRIM(la.customer_country)
FROM loan_application la
WHERE la.customer_country IS NOT NULL
  AND TRIM(la.customer_country) <> ''
  AND NOT EXISTS (SELECT 1 FROM country c WHERE c.name = TRIM(la.customer_country));

-- 2. Ciudades (ciudad -> país)
INSERT INTO city (country_id, name)
SELECT DISTINCT co.id, TRIM(la.customer_city)
FROM loan_application la
JOIN country co ON co.name = TRIM(la.customer_country)
WHERE la.customer_city IS NOT NULL
  AND TRIM(la.customer_city) <> ''
  AND NOT EXISTS (SELECT 1 FROM city ci WHERE ci.country_id = co.id AND ci.name = TRIM(la.customer_city));

-- 3. Clientes: una fila por documento; gana la versión más reciente.
--    El legacy no registraba tipo de documento: se asume 'CC'.
INSERT INTO customer (document_type, document_number, first_name, last_name, email, phone,
                      address_line, city_id, created_at, updated_at, version)
SELECT 'CC',
       src.doc,
       TRIM(src.customer_first_name),
       TRIM(src.customer_last_name),
       LOWER(TRIM(src.customer_email)),
       src.customer_phone,
       src.customer_address,
       ci.id,
       COALESCE(src.first_created, CURRENT_TIMESTAMP),
       COALESCE(src.updated_at, CURRENT_TIMESTAMP),
       0
FROM (
    SELECT la.*,
           TRIM(la.customer_id_number) AS doc,
           ROW_NUMBER() OVER (PARTITION BY TRIM(la.customer_id_number)
                              ORDER BY la.updated_at DESC, la.id DESC) AS rn,
           MIN(la.created_at) OVER (PARTITION BY TRIM(la.customer_id_number)) AS first_created
    FROM loan_application la
) src
LEFT JOIN country co ON co.name = TRIM(src.customer_country)
LEFT JOIN city ci ON ci.country_id = co.id AND ci.name = TRIM(src.customer_city)
WHERE src.rn = 1
  AND NOT EXISTS (SELECT 1 FROM customer cu WHERE cu.document_type = 'CC' AND cu.document_number = src.doc);

-- 4. Perfil financiero (solo si hay ingresos y gastos reportados)
INSERT INTO customer_financial_profile (customer_id, employment_type, company_name, job_title, years_at_job,
                                        monthly_income, monthly_expenses, updated_at)
SELECT cu.id,
       CASE
           WHEN UPPER(TRIM(src.employment_type)) IN ('EMPLOYED', 'SELF_EMPLOYED', 'RETIRED', 'UNEMPLOYED', 'STUDENT')
               THEN UPPER(TRIM(src.employment_type))
           ELSE 'OTHER'
       END,
       src.company_name,
       src.job_title,
       src.years_at_job,
       src.monthly_income,
       src.monthly_expenses,
       COALESCE(src.updated_at, CURRENT_TIMESTAMP)
FROM (
    SELECT la.*,
           ROW_NUMBER() OVER (PARTITION BY TRIM(la.customer_id_number)
                              ORDER BY la.updated_at DESC, la.id DESC) AS rn
    FROM loan_application la
    WHERE la.monthly_income IS NOT NULL
      AND la.monthly_expenses IS NOT NULL
) src
JOIN customer cu ON cu.document_type = 'CC' AND cu.document_number = TRIM(src.customer_id_number)
WHERE src.rn = 1
  AND NOT EXISTS (SELECT 1 FROM customer_financial_profile p WHERE p.customer_id = cu.id);

-- 5. Sucursales (el legacy solo tenía el nombre: el código se deriva de él)
INSERT INTO branch (code, name)
SELECT DISTINCT UPPER(LEFT(REPLACE(TRIM(la.assigned_branch), ' ', '_'), 30)), TRIM(la.assigned_branch)
FROM loan_application la
WHERE la.assigned_branch IS NOT NULL
  AND TRIM(la.assigned_branch) <> ''
  AND NOT EXISTS (SELECT 1 FROM branch b
                  WHERE b.code = UPPER(LEFT(REPLACE(TRIM(la.assigned_branch), ' ', '_'), 30)));

-- 6. Agentes: assigned_agent_id del legacy es el código de empleado.
--    Nombre y sucursal: los de la fila más reciente.
INSERT INTO agent (employee_code, full_name, branch_id)
SELECT CAST(src.assigned_agent_id AS VARCHAR(30)),
       COALESCE(TRIM(src.assigned_agent_name), 'Sin nombre'),
       b.id
FROM (
    SELECT la.*,
           ROW_NUMBER() OVER (PARTITION BY la.assigned_agent_id
                              ORDER BY la.updated_at DESC, la.id DESC) AS rn
    FROM loan_application la
    WHERE la.assigned_agent_id IS NOT NULL
) src
LEFT JOIN branch b ON b.code = UPPER(LEFT(REPLACE(TRIM(src.assigned_branch), ' ', '_'), 30))
WHERE src.rn = 1
  AND NOT EXISTS (SELECT 1 FROM agent a WHERE a.employee_code = CAST(src.assigned_agent_id AS VARCHAR(30)));

-- 7. Burós que aparezcan en el legacy y no estén en el catálogo
INSERT INTO credit_bureau (code, name)
SELECT DISTINCT UPPER(LEFT(REPLACE(TRIM(la.risk_bureau_name), ' ', '_'), 30)), TRIM(la.risk_bureau_name)
FROM loan_application la
WHERE la.risk_bureau_name IS NOT NULL
  AND TRIM(la.risk_bureau_name) <> ''
  AND NOT EXISTS (SELECT 1 FROM credit_bureau cb
                  WHERE cb.code = UPPER(LEFT(REPLACE(TRIM(la.risk_bureau_name), ' ', '_'), 30)));

-- 8. Reportes de riesgo (uno por fila legacy que tenga score).
--    credit_score del cliente era el mismo dato del buró: se usa si falta
--    risk_report_score. source_reference = 'LEGACY-<id>' da trazabilidad.
INSERT INTO risk_report (customer_id, bureau_id, source_reference, score, details, reported_at)
SELECT cu.id,
       COALESCE(cb.id, (SELECT x.id FROM credit_bureau x WHERE x.code = 'LEGACY')),
       'LEGACY-' || CAST(la.id AS VARCHAR(20)),
       COALESCE(la.risk_report_score, la.credit_score),
       la.risk_report_details,
       COALESCE(la.risk_report_date, la.updated_at, CURRENT_TIMESTAMP)
FROM loan_application la
JOIN customer cu ON cu.document_type = 'CC' AND cu.document_number = TRIM(la.customer_id_number)
LEFT JOIN credit_bureau cb ON cb.code = UPPER(LEFT(REPLACE(TRIM(la.risk_bureau_name), ' ', '_'), 30))
WHERE COALESCE(la.risk_report_score, la.credit_score) IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM risk_report rr
                  WHERE rr.source_reference = 'LEGACY-' || CAST(la.id AS VARCHAR(20)));

-- 9. Préstamos (monthly_payment, total_payment, outstanding_balance y
--    next_payment_date NO se copian: son derivados).
INSERT INTO loan (customer_id, agent_id, risk_report_id, principal_amount, term_months, annual_interest_rate,
                  purpose, status, application_date, approval_date, disbursement_date,
                  legacy_application_id, created_at, updated_at, version)
SELECT cu.id,
       ag.id,
       rr.id,
       la.loan_amount,
       la.loan_term_months,
       la.interest_rate,
       la.loan_purpose,
       UPPER(TRIM(COALESCE(la.loan_status, 'PENDING'))),
       COALESCE(la.application_date, la.created_at, CURRENT_TIMESTAMP),
       la.approval_date,
       la.disbursement_date,
       la.id,
       COALESCE(la.created_at, CURRENT_TIMESTAMP),
       COALESCE(la.updated_at, CURRENT_TIMESTAMP),
       0
FROM loan_application la
JOIN customer cu ON cu.document_type = 'CC' AND cu.document_number = TRIM(la.customer_id_number)
LEFT JOIN agent ag ON ag.employee_code = CAST(la.assigned_agent_id AS VARCHAR(30))
LEFT JOIN risk_report rr ON rr.source_reference = 'LEGACY-' || CAST(la.id AS VARCHAR(20))
WHERE NOT EXISTS (SELECT 1 FROM loan l WHERE l.legacy_application_id = la.id);

-- 10. Estado inicial en el historial
INSERT INTO loan_status_history (loan_id, from_status, to_status, reason, changed_at)
SELECT l.id, NULL, l.status, 'Migrado desde loan_application', l.updated_at
FROM loan l
WHERE l.legacy_application_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM loan_status_history h WHERE h.loan_id = l.id);

-- 11. Verificaciones antifraude
INSERT INTO fraud_check (loan_id, result, score, fraud_type, reason, checked_at)
SELECT l.id,
       UPPER(TRIM(la.fraud_check_status)),
       COALESCE(la.fraud_check_score, 0),
       COALESCE(la.fraud_check_type, 'NONE'),
       la.fraud_check_reason,
       COALESCE(la.fraud_check_date, la.updated_at, CURRENT_TIMESTAMP)
FROM loan_application la
JOIN loan l ON l.legacy_application_id = la.id
WHERE la.fraud_check_status IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM fraud_check f WHERE f.loan_id = l.id);

-- 12. Pagos: payment_history es texto libre sin formato confiable. Se
--     conserva en la tabla legacy y el capital ya amortizado se registra
--     como un único ajuste, de modo que el saldo derivado
--     (principal - SUM(principal_portion)) coincide con outstanding_balance.
INSERT INTO payment (loan_id, principal_portion, interest_portion, payment_date, payment_type, status, created_at)
SELECT l.id,
       la.loan_amount - la.outstanding_balance,
       0,
       CAST(COALESCE(la.last_payment_date, la.updated_at, CURRENT_TIMESTAMP) AS DATE),
       'LEGACY_ADJUSTMENT',
       'COMPLETED',
       CURRENT_TIMESTAMP
FROM loan_application la
JOIN loan l ON l.legacy_application_id = la.id
WHERE la.outstanding_balance IS NOT NULL
  AND la.loan_amount - la.outstanding_balance > 0
  AND NOT EXISTS (SELECT 1 FROM payment p WHERE p.loan_id = l.id AND p.payment_type = 'LEGACY_ADJUSTMENT');
