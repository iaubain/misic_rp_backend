-- ---------------------------------------------------------------------------
-- One-off patch to bring an already-deployed test box up to the 0.0.7 shape.
--
-- Covers the three changes that the seeder USED to refresh on every boot but
-- doesn't any more (0.0.5+ respects operator edits):
--   1. MOMO integration template: success_criteria + error_mapping
--      (removes 307 from the success whitelist + adds the MOMO_UNKNOWN_SP_REQUEST
--      row so 307 responses get a proper error code instead of UPSTREAM_200).
--   2. CASH method form_config         — adds `order` + `isEditable` keys,
--      plate `isEditable:false`.
--   3. MOMO_MTN / MOMO_AIRTEL form_config — adds `order` + `isEditable` keys,
--      plate `isEditable:false`, re-ordered so Payer MSISDN (0) sits above
--      Amount (1), plate at 2, Description last.
--
-- Regex escaping (important — this is what tripped us the first time):
--   The stored JSON must contain `\\d` (two chars) so Jackson reads one `\d`
--   into the Java string and Pattern matches digits. NO_BACKSLASH_ESCAPES
--   turns off MariaDB's own backslash interpretation, so a SQL literal `'\\d'`
--   is persisted verbatim as `\\d`. Without that mode we'd need `'\\\\d'`.
--   Writing `'\d'` (either mode) lands as invalid JSON and crashes Jackson.
-- ---------------------------------------------------------------------------

SET @old_sql_mode := @@SESSION.sql_mode;
SET SESSION sql_mode = CONCAT(@old_sql_mode, ',NO_BACKSLASH_ESCAPES');

-- Preview row counts before changes (should be 1 each on a healthy test box)
SELECT 'momo tpl', COUNT(*) FROM integration_templates WHERE name = 'misic-momo-initiate-payment'   AND deleted_at IS NULL
UNION ALL SELECT 'cash',    COUNT(*) FROM payment_methods      WHERE name = 'CASH'        AND deleted_at IS NULL
UNION ALL SELECT 'mtn',     COUNT(*) FROM payment_methods      WHERE name = 'MOMO_MTN'    AND deleted_at IS NULL
UNION ALL SELECT 'airtel',  COUNT(*) FROM payment_methods      WHERE name = 'MOMO_AIRTEL' AND deleted_at IS NULL;

-- ---------------------------------------------------------------------------
-- 1. MOMO integration template: success + error mapping
-- ---------------------------------------------------------------------------
UPDATE integration_templates
   SET success_criteria = '{"expectedStatus":[200],"bodyConditions":[{"path":"$.REQUESTSTATUS","op":"IN","value":["200","301"]}]}',
       error_mapping    = '[{"path":"$.REQUESTSTATUS","value":"307","code":"MOMO_UNKNOWN_SP_REQUEST","message":"Unknown/new SP request — treated as failure per upstream","permanent":true},{"path":"$.REQUESTSTATUS","value":"400","code":"MOMO_REJECTED","message":"Subscriber rejected the PIN prompt","permanent":true},{"path":"$.REQUESTSTATUS","value":"401","code":"MOMO_UNAUTHORISED","message":"Operator not authorised for this plate","permanent":true},{"path":"$.REQUESTSTATUS","value":"402","code":"MOMO_INSUFFICIENT","message":"Insufficient balance","permanent":true},{"path":"$.REQUESTSTATUS","value":"403","code":"MOMO_CAP_REACHED","message":"Daily/monthly MoMo cap reached","permanent":true},{"path":"$.REQUESTSTATUS","value":"404","code":"MOMO_DEST_NOT_FOUND","message":"Destination not found","permanent":true},{"path":"$.REQUESTSTATUS","value":"406","code":"MOMO_SP_MISMATCH","message":"MSISDN not on the declared SP","permanent":true},{"path":"$.REQUESTSTATUS","value":"408","code":"MOMO_PIN_TIMEOUT","message":"Subscriber never confirmed PIN","permanent":true},{"path":"$.REQUESTSTATUS","value":"409","code":"MOMO_DUPLICATE","message":"Duplicate paymentRef (first call wins)","permanent":true},{"path":"$.REQUESTSTATUS","value":"500","code":"MOMO_UPSTREAM_ERROR","message":"MoMo gateway internal error","permanent":false},{"path":"$.REQUESTSTATUS","value":"503","code":"MOMO_UPSTREAM_OUTAGE","message":"MoMo partner outage","permanent":false}]',
       updated_date     = NOW()
 WHERE name = 'misic-momo-initiate-payment' AND deleted_at IS NULL;

-- ---------------------------------------------------------------------------
-- 2. CASH method form_config  (amount regex has \\d + \\.)
-- ---------------------------------------------------------------------------
UPDATE payment_methods
   SET form_config = '[{"fieldName":"amount","alias":"Amount","typeConfiguration":{"type":"NUMBER","validation":{"regex":"^\\d+(\\.\\d{1,2})?$","min":1,"max":10,"required":true}},"value":{"source":"FORM"},"isVisible":true,"order":0,"isEditable":true},{"fieldName":"dest_plate_num","alias":"Plate number","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":16,"required":true}},"value":{"source":"FORM"},"isVisible":true,"order":1,"isEditable":false},{"fieldName":"paid_by","alias":"Paid by (optional)","typeConfiguration":{"type":"TEXT","validation":{"min":0,"max":120,"required":false}},"value":{"source":"FORM"},"isVisible":false,"order":99,"isEditable":true},{"fieldName":"parkingLogId","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":0,"max":60,"required":false}},"value":{"source":"FORM"},"isVisible":false,"order":100,"isEditable":false},{"fieldName":"paymentRef","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":60,"required":false}},"value":{"source":"FORM_OR_AUTO","path":"parkingLogId","generator":"TXN_ID"},"isVisible":false,"order":101,"isEditable":false},{"fieldName":"id","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":60,"required":false}},"value":{"source":"AUTO","generator":"TXN_ID"},"isVisible":false,"order":102,"isEditable":false},{"fieldName":"paymentDate","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":0,"max":40,"required":false}},"value":{"source":"AUTO","generator":"NOW_UPSTREAM_DATETIME"},"isVisible":false,"order":103,"isEditable":false},{"fieldName":"savedDate","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":0,"max":40,"required":false}},"value":{"source":"AUTO","generator":"NOW_UPSTREAM_DATETIME"},"isVisible":false,"order":104,"isEditable":false},{"fieldName":"savedBy","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":40,"required":false}},"value":{"source":"TOKEN","path":"userId"},"isVisible":false,"order":105,"isEditable":false},{"fieldName":"savedByUserId","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":40,"required":false}},"value":{"source":"TOKEN","path":"userId"},"isVisible":false,"order":106,"isEditable":false},{"fieldName":"savedByUserName","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":40,"required":false}},"value":{"source":"TOKEN","path":"userId"},"isVisible":false,"order":107,"isEditable":false},{"fieldName":"savedByName","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":0,"max":120,"required":false}},"value":{"source":"TOKEN","path":"names"},"isVisible":false,"order":108,"isEditable":false}]',
       updated_date = NOW()
 WHERE name = 'CASH' AND deleted_at IS NULL;

-- ---------------------------------------------------------------------------
-- 3. MOMO_MTN method form_config  (paymentSPId STATIC = 2484)
-- ---------------------------------------------------------------------------
UPDATE payment_methods
   SET form_config = '[{"fieldName":"paymentSPAccountId","alias":"Payer MSISDN","typeConfiguration":{"type":"NUMBER","validation":{"regex":"^(?:2507[2-9]\\d{7}|07[2-9]\\d{7})$","min":10,"max":12,"required":true}},"value":{"source":"FORM"},"isVisible":true,"order":0,"isEditable":true},{"fieldName":"amount","alias":"Amount","typeConfiguration":{"type":"NUMBER","validation":{"regex":"^\\d+$","min":1,"max":10,"required":true}},"value":{"source":"FORM"},"isVisible":true,"order":1,"isEditable":true},{"fieldName":"destAccountId","alias":"Plate number","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":16,"required":true}},"value":{"source":"FORM"},"isVisible":true,"order":2,"isEditable":false},{"fieldName":"descr","alias":"Description","typeConfiguration":{"type":"TEXT","validation":{"min":0,"max":60,"required":false}},"value":{"source":"FORM"},"isVisible":true,"order":99,"isEditable":true},{"fieldName":"parkingLogId","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":0,"max":60,"required":false}},"value":{"source":"FORM"},"isVisible":false,"order":100,"isEditable":false},{"fieldName":"destChargeId","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":120,"required":false}},"value":{"source":"FORM_OR_AUTO","path":"parkingLogId","generator":"TXN_ID"},"isVisible":false,"order":101,"isEditable":false},{"fieldName":"paymentRef","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":60,"required":false}},"value":{"source":"AUTO","generator":"TXN_ID"},"isVisible":false,"order":102,"isEditable":false},{"fieldName":"paymentSPId","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":0,"max":8,"required":false}},"value":{"source":"STATIC","value":"2484"},"isVisible":false,"order":103,"isEditable":false},{"fieldName":"initiatedByUserId","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":40,"required":false}},"value":{"source":"TOKEN","path":"userId"},"isVisible":false,"order":104,"isEditable":false},{"fieldName":"initiatedByMsisdn","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":20,"required":false}},"value":{"source":"TOKEN","path":"phoneNumber"},"isVisible":false,"order":105,"isEditable":false}]',
       updated_date = NOW()
 WHERE name = 'MOMO_MTN' AND deleted_at IS NULL;

-- ---------------------------------------------------------------------------
-- 4. MOMO_AIRTEL method form_config  (paymentSPId STATIC = 3382)
-- ---------------------------------------------------------------------------
UPDATE payment_methods
   SET form_config = '[{"fieldName":"paymentSPAccountId","alias":"Payer MSISDN","typeConfiguration":{"type":"NUMBER","validation":{"regex":"^(?:2507[2-9]\\d{7}|07[2-9]\\d{7})$","min":10,"max":12,"required":true}},"value":{"source":"FORM"},"isVisible":true,"order":0,"isEditable":true},{"fieldName":"amount","alias":"Amount","typeConfiguration":{"type":"NUMBER","validation":{"regex":"^\\d+$","min":1,"max":10,"required":true}},"value":{"source":"FORM"},"isVisible":true,"order":1,"isEditable":true},{"fieldName":"destAccountId","alias":"Plate number","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":16,"required":true}},"value":{"source":"FORM"},"isVisible":true,"order":2,"isEditable":false},{"fieldName":"descr","alias":"Description","typeConfiguration":{"type":"TEXT","validation":{"min":0,"max":60,"required":false}},"value":{"source":"FORM"},"isVisible":true,"order":99,"isEditable":true},{"fieldName":"parkingLogId","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":0,"max":60,"required":false}},"value":{"source":"FORM"},"isVisible":false,"order":100,"isEditable":false},{"fieldName":"destChargeId","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":120,"required":false}},"value":{"source":"FORM_OR_AUTO","path":"parkingLogId","generator":"TXN_ID"},"isVisible":false,"order":101,"isEditable":false},{"fieldName":"paymentRef","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":60,"required":false}},"value":{"source":"AUTO","generator":"TXN_ID"},"isVisible":false,"order":102,"isEditable":false},{"fieldName":"paymentSPId","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":0,"max":8,"required":false}},"value":{"source":"STATIC","value":"3382"},"isVisible":false,"order":103,"isEditable":false},{"fieldName":"initiatedByUserId","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":40,"required":false}},"value":{"source":"TOKEN","path":"userId"},"isVisible":false,"order":104,"isEditable":false},{"fieldName":"initiatedByMsisdn","alias":"","typeConfiguration":{"type":"TEXT","validation":{"min":1,"max":20,"required":false}},"value":{"source":"TOKEN","path":"phoneNumber"},"isVisible":false,"order":105,"isEditable":false}]',
       updated_date = NOW()
 WHERE name = 'MOMO_AIRTEL' AND deleted_at IS NULL;

-- Reset sql_mode
SET SESSION sql_mode = @old_sql_mode;

-- Sanity — pull the first-field regex back out. Should contain `\\d` (two chars).
SELECT name,
       JSON_EXTRACT(success_criteria, '$.bodyConditions[0].value') AS success_values,
       JSON_LENGTH(error_mapping)                                  AS error_rows
  FROM integration_templates
 WHERE name = 'misic-momo-initiate-payment' AND deleted_at IS NULL;

SELECT name,
       JSON_LENGTH(form_config)                                              AS fields,
       JSON_EXTRACT(form_config, '$[0].fieldName')                           AS first_field,
       JSON_EXTRACT(form_config, '$[0].typeConfiguration.validation.regex')  AS first_regex,
       JSON_EXTRACT(form_config, '$[0].order')                               AS first_order,
       JSON_EXTRACT(form_config, '$[0].isEditable')                          AS first_editable
  FROM payment_methods
 WHERE name IN ('CASH', 'MOMO_MTN', 'MOMO_AIRTEL') AND deleted_at IS NULL
 ORDER BY name;
