-- =====================================================================
-- Carga de volumen para medir las consultas calientes con EXPLAIN ANALYZE.
-- Ejecutar SOLO en un ambiente local/desechable después de las migraciones.
--   200.000 clientes, 600.000 préstamos, 1.200.000 pagos,
--   600.000 verificaciones antifraude, 200.000 reportes de buró.
-- =====================================================================
INSERT INTO country (name) VALUES ('Colombia') ON CONFLICT DO NOTHING;
INSERT INTO city (country_id, name)
SELECT (SELECT id FROM country WHERE name = 'Colombia'), 'Ciudad ' || g
FROM generate_series(1, 50) g ON CONFLICT DO NOTHING;

INSERT INTO branch (code, name, city_id)
SELECT 'B' || g, 'Sucursal ' || g, (SELECT MIN(id) FROM city) + (g % 50)
FROM generate_series(1, 100) g;

INSERT INTO agent (employee_code, full_name, branch_id)
SELECT 'E' || g, 'Agente ' || g, (SELECT MIN(id) FROM branch) + (g % 100)
FROM generate_series(1, 1000) g;

INSERT INTO customer (document_type, document_number, first_name, last_name, email, phone, city_id,
                      created_at, updated_at)
SELECT 'CC', (1000000000 + g)::text, 'Nombre' || g, 'Apellido' || g, 'cliente' || g || '@correo.com',
       '300' || lpad(g::text, 7, '0'), (SELECT MIN(id) FROM city) + (g % 50),
       now() - (g % 1000) * interval '1 day', now()
FROM generate_series(1, 200000) g;

INSERT INTO customer_financial_profile (customer_id, employment_type, monthly_income, monthly_expenses, updated_at)
SELECT id, 'EMPLOYED', 3000000 + (id % 20) * 500000, 1000000 + (id % 10) * 200000, now() FROM customer;

INSERT INTO risk_report (customer_id, bureau_id, source_reference, score, details, reported_at)
SELECT c.id, (SELECT id FROM credit_bureau WHERE code = 'DATACREDITO'), 'PERF-' || c.id,
       300 + (c.id * 37 % 551), 'seed', now() - (c.id % 60) * interval '1 day'
FROM customer c;

INSERT INTO loan (customer_id, agent_id, risk_report_id, principal_amount, term_months, annual_interest_rate,
                  purpose, status, application_date, created_at, updated_at)
SELECT c.id,
       (SELECT MIN(id) FROM agent) + ((c.id + k) % 1000),
       r.id,
       1000000 + ((c.id * k) % 50) * 500000,
       12 * (1 + (c.id + k) % 5),
       0.1200 + ((c.id + k) % 10) / 100.0,
       'Libre inversión',
       (ARRAY['PENDING','UNDER_REVIEW','APPROVED','REJECTED','DISBURSED','PAID_OFF'])[1 + (c.id + k) % 6],
       now() - ((c.id + k * 97) % 730) * interval '1 day',
       now(), now()
FROM customer c
JOIN risk_report r ON r.customer_id = c.id
CROSS JOIN generate_series(1, 3) k;

INSERT INTO fraud_check (loan_id, result, score, fraud_type, reason, checked_at)
SELECT id, (ARRAY['APPROVED','APPROVED','APPROVED','MANUAL_REVIEW','REJECTED'])[1 + id % 5], (id % 100)::int,
       'NONE', 'seed', application_date + interval '1 minute'
FROM loan;

INSERT INTO payment (loan_id, principal_portion, interest_portion, payment_date, payment_type, status, created_at)
SELECT l.id, 50000, 10000, (l.application_date + m * interval '30 day')::date, 'INSTALLMENT', 'COMPLETED', now()
FROM loan l CROSS JOIN generate_series(1, 4) m
WHERE l.status IN ('DISBURSED', 'PAID_OFF');

ANALYZE;
