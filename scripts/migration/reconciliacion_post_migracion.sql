-- =====================================================================
-- Reconciliación DESPUÉS de ejecutar V4: legacy vs normalizado.
-- =====================================================================

-- 1. Toda fila legacy tiene su préstamo (esperado: 0)
SELECT COUNT(*) AS filas_sin_migrar
FROM loan_application la
WHERE NOT EXISTS (SELECT 1 FROM loan l WHERE l.legacy_application_id = la.id);

-- 2. Un cliente por documento (esperado: legacy_documentos = clientes_migrados)
SELECT (SELECT COUNT(DISTINCT TRIM(customer_id_number)) FROM loan_application) AS legacy_documentos,
       (SELECT COUNT(*) FROM customer c
         WHERE EXISTS (SELECT 1 FROM loan l WHERE l.customer_id = c.id AND l.legacy_application_id IS NOT NULL))
           AS clientes_migrados;

-- 3. Montos totales iguales (esperado: diferencia = 0)
SELECT (SELECT SUM(loan_amount) FROM loan_application)
     - (SELECT SUM(principal_amount) FROM loan WHERE legacy_application_id IS NOT NULL) AS diferencia_monto;

-- 4. Saldo derivado = saldo legacy (esperado: 0 filas)
SELECT la.id, la.outstanding_balance,
       l.principal_amount - COALESCE(SUM(p.principal_portion), 0) AS saldo_derivado
FROM loan_application la
JOIN loan l ON l.legacy_application_id = la.id
LEFT JOIN payment p ON p.loan_id = l.id AND p.status = 'COMPLETED'
WHERE la.outstanding_balance IS NOT NULL
GROUP BY la.id, la.outstanding_balance, l.principal_amount
HAVING la.outstanding_balance <> l.principal_amount - COALESCE(SUM(p.principal_portion), 0);

-- 5. Verificaciones antifraude migradas (esperado: iguales)
SELECT (SELECT COUNT(*) FROM loan_application WHERE fraud_check_status IS NOT NULL) AS legacy,
       (SELECT COUNT(*) FROM fraud_check f JOIN loan l ON l.id = f.loan_id
         WHERE l.legacy_application_id IS NOT NULL) AS migradas;
