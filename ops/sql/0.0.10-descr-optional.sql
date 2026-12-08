-- ---------------------------------------------------------------------------
-- One-off patch to flip MoMo "Description" to optional on existing deployments.
--
-- The seeder no longer force-refreshes form_config on boot (0.0.5+ respects
-- operator edits), so this change needs a one-off SQL to land on already-
-- deployed boxes. Surgical REPLACE() — only touches the one JSON fragment
-- for the `descr` field, leaving everything else alone.
--
-- Change:
--   "validation":{"min":1,"max":60,"required":true}
--   →
--   "validation":{"min":0,"max":60,"required":false}
-- (same max, visibility, order, editability, source — only min + required flip)
-- ---------------------------------------------------------------------------

UPDATE payment_methods
   SET form_config = REPLACE(
         form_config,
         '{"fieldName":"descr","alias":"Description","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":60,"required":true}},"value":{"source":"FORM"},"isVisible":true,"order":99,"isEditable":true}',
         '{"fieldName":"descr","alias":"Description","typeConfiguration":{"type":"TEXT","validation":{"min":0,"max":60,"required":false}},"value":{"source":"FORM"},"isVisible":true,"order":99,"isEditable":true}'
       ),
       updated_date = NOW()
 WHERE name IN ('MOMO_MTN', 'MOMO_AIRTEL')
   AND deleted_at IS NULL
   AND form_config LIKE '%"fieldName":"descr"%"required":true%';

-- Sanity — pull just the descr entry back
SELECT name,
       JSON_EXTRACT(form_config, '$[3].fieldName')                                   AS field,
       JSON_EXTRACT(form_config, '$[3].typeConfiguration.validation.required')       AS required,
       JSON_EXTRACT(form_config, '$[3].typeConfiguration.validation.min')            AS min_len
  FROM payment_methods
 WHERE name IN ('MOMO_MTN', 'MOMO_AIRTEL') AND deleted_at IS NULL
 ORDER BY name;
