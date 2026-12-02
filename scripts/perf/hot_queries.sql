-- Consultas calientes del servicio, tal como las genera Spring Data / JPA.
\timing on

\echo '--- Q1: préstamos de un cliente (GET /loans?customerId=)'
EXPLAIN (ANALYZE, BUFFERS)
SELECT * FROM loan WHERE customer_id = 123456 ORDER BY application_date DESC;

\echo '--- Q2: cliente + ciudad + país + perfil (GET /customers/{id})'
EXPLAIN (ANALYZE, BUFFERS)
SELECT c.*, ci.name, co.name, p.*
FROM customer c
LEFT JOIN city ci ON ci.id = c.city_id
LEFT JOIN country co ON co.id = ci.country_id
LEFT JOIN customer_financial_profile p ON p.customer_id = c.id
WHERE c.id = 123456;

\echo '--- Q3: saldo derivado de un préstamo (sustituye outstanding_balance)'
EXPLAIN (ANALYZE, BUFFERS)
SELECT COALESCE(SUM(principal_portion), 0) FROM payment WHERE loan_id = 300001 AND status = 'COMPLETED';

\echo '--- Q4: último reporte vigente del buró para un cliente (reutilización)'
EXPLAIN (ANALYZE, BUFFERS)
SELECT * FROM risk_report WHERE customer_id = 123456 ORDER BY reported_at DESC, id DESC LIMIT 1;

\echo '--- Q5: última verificación antifraude de un préstamo'
EXPLAIN (ANALYZE, BUFFERS)
SELECT * FROM fraud_check WHERE loan_id = 300001 ORDER BY checked_at DESC, id DESC LIMIT 1;

\echo '--- Q6: bandeja de solicitudes pendientes (GET /loans?status=PENDING)'
EXPLAIN (ANALYZE, BUFFERS)
SELECT * FROM loan WHERE status = 'PENDING' ORDER BY application_date ASC LIMIT 100;

\echo '--- Q7: vista completa de solicitud (5 JOINs)'
EXPLAIN (ANALYZE, BUFFERS)
SELECT c.first_name, c.email, l.id, l.principal_amount, l.status, fc.result, rr.score, a.full_name, b.name
FROM loan l
JOIN customer c ON c.id = l.customer_id
LEFT JOIN risk_report rr ON rr.id = l.risk_report_id
LEFT JOIN agent a ON a.id = l.agent_id
LEFT JOIN branch b ON b.id = a.branch_id
LEFT JOIN LATERAL (SELECT result FROM fraud_check f WHERE f.loan_id = l.id
                   ORDER BY checked_at DESC LIMIT 1) fc ON true
WHERE l.id = 300001;

\echo '--- Q8: lock de préstamo para registrar un pago'
BEGIN;
EXPLAIN (ANALYZE) SELECT * FROM loan WHERE id = 300001 FOR UPDATE;
ROLLBACK;
