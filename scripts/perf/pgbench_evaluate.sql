-- Transacción equivalente a POST /loans/{id}/evaluation (con reporte de buró reutilizado).
-- Uso: pgbench -n -c 30 -j 4 -T 20 -f pgbench_evaluate.sql loans_db
\set cid random(1, 200000)
\set lid random(1, 600000)
BEGIN;
SELECT id, status, principal_amount FROM loan WHERE id = :lid FOR UPDATE;
SELECT c.id, c.email, p.monthly_income, p.monthly_expenses FROM customer c LEFT JOIN customer_financial_profile p ON p.customer_id = c.id WHERE c.id = :cid;
SELECT id, score FROM risk_report WHERE customer_id = :cid ORDER BY reported_at DESC, id DESC LIMIT 1;
INSERT INTO fraud_check (loan_id, result, score, fraud_type, reason, checked_at) VALUES (:lid, 'APPROVED', 10, 'NONE', 'bench', now());
UPDATE loan SET updated_at = now(), version = version + 1 WHERE id = :lid;
INSERT INTO loan_status_history (loan_id, from_status, to_status, reason, changed_at) VALUES (:lid, 'PENDING', 'APPROVED', 'bench', now());
SELECT COALESCE(SUM(principal_portion), 0) FROM payment WHERE loan_id = :lid AND status = 'COMPLETED';
COMMIT;
