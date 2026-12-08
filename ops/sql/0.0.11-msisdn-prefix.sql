-- ---------------------------------------------------------------------------
-- One-off patch: add `prefix:"250"` to the MoMo Payer MSISDN form field.
--
-- Resolver-side behaviour (ContextResolver.applyPrefixPostfix):
--   input "0785534672"   -> leading 0 stripped, "250" prepended -> "250785534672"
--   input "785534672"    -> no leading 0, "250" prepended        -> "250785534672"
--   input "250785534672" -> already starts with prefix, no-op    -> "250785534672"
--
-- NO_BACKSLASH_ESCAPES so the \d regex escapes already in form_config stay valid
-- JSON. Surgical REPLACE on the exact paymentSPAccountId fragment — no risk to
-- other operator edits on the row.
-- ---------------------------------------------------------------------------

SET @old_sql_mode := @@SESSION.sql_mode;
SET SESSION sql_mode = CONCAT(@old_sql_mode, ',NO_BACKSLASH_ESCAPES');

UPDATE payment_methods
   SET form_config = REPLACE(
         form_config,
         '{"fieldName":"paymentSPAccountId","alias":"Payer MSISDN","typeConfiguration":{"type":"NUMBER","validation":{"regex":"^(?:2507[2-9]\\d{7}|07[2-9]\\d{7})$","min":10,"max":12,"required":true}},"value":{"source":"FORM"},"isVisible":true,"order":0,"isEditable":true}',
         '{"fieldName":"paymentSPAccountId","alias":"Payer MSISDN","typeConfiguration":{"type":"NUMBER","validation":{"regex":"^(?:2507[2-9]\\d{7}|07[2-9]\\d{7})$","min":10,"max":12,"required":true}},"value":{"source":"FORM"},"isVisible":true,"order":0,"isEditable":true,"prefix":"250"}'
       ),
       updated_date = NOW()
 WHERE name IN ('MOMO_MTN', 'MOMO_AIRTEL')
   AND deleted_at IS NULL
   AND form_config LIKE '%"fieldName":"paymentSPAccountId"%'
   AND form_config NOT LIKE '%"prefix":"250"%';

SET SESSION sql_mode = @old_sql_mode;

-- Sanity — pull the first field's prefix back out. Expect "250" on both rows.
SELECT name,
       JSON_EXTRACT(form_config, '$[0].fieldName') AS field,
       JSON_EXTRACT(form_config, '$[0].prefix')    AS prefix
  FROM payment_methods
 WHERE name IN ('MOMO_MTN', 'MOMO_AIRTEL') AND deleted_at IS NULL
 ORDER BY name;
