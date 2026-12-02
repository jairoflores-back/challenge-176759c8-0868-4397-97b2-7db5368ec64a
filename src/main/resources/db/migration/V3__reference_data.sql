-- =====================================================================
-- V3: Datos de referencia (catálogo de burós de riesgo).
-- 'LEGACY' agrupa reportes migrados cuyo buró de origen no se registró.
-- =====================================================================
INSERT INTO credit_bureau (code, name) VALUES ('DATACREDITO', 'DataCrédito Experian');
INSERT INTO credit_bureau (code, name) VALUES ('TRANSUNION', 'TransUnion');
INSERT INTO credit_bureau (code, name) VALUES ('LEGACY', 'Origen no registrado (migración legacy)');
