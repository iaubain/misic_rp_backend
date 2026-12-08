-- ---------------------------------------------------------------------------
-- RECOVERY: unblock the parking-manager container that is crash-looping with
--   "Unrecognized character escape 'd'" because the 0.0.7 patch wrote invalid
--   JSON escapes (raw `\d` and `\.`) into payment_methods.form_config.
--
-- Cheap fix: use REPLACE() to turn each bad escape into its valid JSON form:
--   `\d` → `\\d`   (so Jackson reads one literal `\d` into the string,
--                   Java Pattern then matches digits)
--   `\.` → `\\.`   (same pattern for the literal dot)
--
-- NO_BACKSLASH_ESCAPES puts us in standard-SQL string mode so the literal
-- `\d` / `\\d` we put in SQL strings is persisted verbatim.
--
-- Idempotent on correctly-shaped rows: `REPLACE` only matches rows that still
-- contain the broken sequence, so rerunning won't double-escape.
-- Run BEFORE starting the container.
-- ---------------------------------------------------------------------------

SET @old_sql_mode := @@SESSION.sql_mode;
SET SESSION sql_mode = CONCAT(@old_sql_mode, ',NO_BACKSLASH_ESCAPES');

UPDATE payment_methods
   SET form_config  = REPLACE(REPLACE(form_config, '\d', '\\d'), '\.', '\\.'),
       updated_date = NOW()
 WHERE name IN ('CASH', 'MOMO_MTN', 'MOMO_AIRTEL')
   AND deleted_at IS NULL
   AND (form_config LIKE '%\d%' OR form_config LIKE '%\.%');

SET SESSION sql_mode = @old_sql_mode;

-- Sanity — pull the first-field regex back out. For CASH / MTN / AIRTEL the
-- first-field regex should now contain `\\d` (two chars) in stored form.
SELECT name,
       JSON_EXTRACT(form_config, '$[0].fieldName')                           AS first_field,
       JSON_EXTRACT(form_config, '$[0].typeConfiguration.validation.regex')  AS first_regex
  FROM payment_methods
 WHERE name IN ('CASH', 'MOMO_MTN', 'MOMO_AIRTEL') AND deleted_at IS NULL
 ORDER BY name;
