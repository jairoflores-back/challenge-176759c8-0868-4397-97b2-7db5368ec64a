-- =====================================================================
-- Pre-validación de loan_application ANTES de ejecutar V4.
-- Cada consulta debe devolver 0 filas; si devuelve algo, V4 fallaría
-- (fail-fast) o tomaría una decisión que negocio debe aprobar.
-- =====================================================================

-- 1. Un mismo email usado por documentos distintos (violaría uk_customer_email)
SELECT LOWER(TRIM(customer_email)) AS email, COUNT(DISTINCT TRIM(customer_id_number)) AS documentos
FROM loan_application
GROUP BY LOWER(TRIM(customer_email))
HAVING COUNT(DISTINCT TRIM(customer_id_number)) > 1;

-- 2. Clientes con datos contradictorios entre filas (informativo: V4 toma la más reciente)
SELECT TRIM(customer_id_number) AS documento,
       COUNT(DISTINCT LOWER(TRIM(customer_email))) AS emails,
       COUNT(DISTINCT customer_phone) AS telefonos,
       COUNT(DISTINCT customer_address) AS direcciones
FROM loan_application
GROUP BY TRIM(customer_id_number)
HAVING COUNT(DISTINCT LOWER(TRIM(customer_email))) > 1
    OR COUNT(DISTINCT customer_phone) > 1
    OR COUNT(DISTINCT customer_address) > 1;

-- 3. Estados de préstamo fuera del ciclo de vida
SELECT loan_status, COUNT(*)
FROM loan_application
WHERE UPPER(TRIM(COALESCE(loan_status, 'PENDING'))) NOT IN
      ('PENDING', 'UNDER_REVIEW', 'APPROVED', 'REJECTED', 'DISBURSED', 'PAID_OFF', 'CANCELLED')
GROUP BY loan_status;

-- 4. Monto, plazo o tasa inválidos (la tasa debe ser fracción: 0.18, no 18)
SELECT id, loan_amount, loan_term_months, interest_rate
FROM loan_application
WHERE loan_amount <= 0 OR loan_term_months NOT BETWEEN 1 AND 360 OR interest_rate < 0 OR interest_rate >= 1;

-- 5. Scores de buró fuera de 300-850
SELECT id, risk_report_score, credit_score
FROM loan_application
WHERE COALESCE(risk_report_score, credit_score) NOT BETWEEN 300 AND 850;

-- 6. Resultados antifraude fuera de catálogo o score fuera de 0-100
SELECT id, fraud_check_status, fraud_check_score
FROM loan_application
WHERE fraud_check_status IS NOT NULL
  AND (UPPER(TRIM(fraud_check_status)) NOT IN ('APPROVED', 'REJECTED', 'MANUAL_REVIEW')
       OR COALESCE(fraud_check_score, 0) NOT BETWEEN 0 AND 100);

-- 7. Saldo mayor al monto prestado (dato corrupto)
SELECT id, loan_amount, outstanding_balance
FROM loan_application
WHERE outstanding_balance > loan_amount OR outstanding_balance < 0;

-- 8. Un agente con nombres distintos en distintas filas (informativo: gana la más reciente)
SELECT assigned_agent_id, COUNT(DISTINCT assigned_agent_name) AS nombres, COUNT(DISTINCT assigned_branch) AS sucursales
FROM loan_application
WHERE assigned_agent_id IS NOT NULL
GROUP BY assigned_agent_id
HAVING COUNT(DISTINCT assigned_agent_name) > 1 OR COUNT(DISTINCT assigned_branch) > 1;
