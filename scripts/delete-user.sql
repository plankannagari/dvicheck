-- =============================================================================================
-- delete-user.sql — remove ONE user and everything that belongs to them (Day 40).
--
-- Meant for the dedicated production TEST user (smoke-test cleanup). Do NOT run it on a real
-- customer without thought: it also deletes referral rows that involve OTHER users (see step 9),
-- and it does not touch data held outside Postgres (see the end of this file).
--
-- Usage (read the preview first; the script ends in ROLLBACK, so a plain run changes nothing):
--
--     psql -v ON_ERROR_STOP=1 -v phone='+1XXXXXXXXXX' -d <database> -f scripts/delete-user.sql
--
-- The phone number is passed with -v on the command line, never written into this file.
-- To actually delete: copy this file, change the final ROLLBACK to COMMIT in the copy, re-run.
-- =============================================================================================

\if :{?phone}
\else
  \set phone '<TEST_PHONE>'   -- placeholder only; it matches no user, so the script stops below
\endif

\set ON_ERROR_STOP on
\pset footer off

BEGIN;

-- ---------------------------------------------------------------------------------------------
-- 1. Find the user (exactly one row, or stop)
-- ---------------------------------------------------------------------------------------------
SELECT count(*) = 1 AS found FROM users WHERE phone = :'phone' \gset
\if :found
\else
  \echo 'No user with that phone number - nothing to do. (Pass it with -v phone=+1XXXXXXXXXX)'
  ROLLBACK;
  \quit
\endif

SELECT id AS uid FROM users WHERE phone = :'phone' \gset
\echo
\echo 'User found:' :uid

-- ---------------------------------------------------------------------------------------------
-- 2. FK discovery: every foreign key that points at users(id), straight from the catalog.
--    If a table appears here that is NOT handled in step 4, STOP and extend this script.
--    (Day 40 list: bills, budget_alert_log, item_feedback, pantry_memory, referral x2,
--     shopping_lists, weekly_coach_message -> all ON DELETE CASCADE; admin_audit_log.admin_id
--     -> ON DELETE SET NULL. admin_audit_log.target_user_id has NO foreign key, by design.)
-- ---------------------------------------------------------------------------------------------
\echo
\echo '== Foreign keys referencing users(id)'
SELECT c.conrelid::regclass AS "table",
       a.attname            AS "column",
       CASE c.confdeltype WHEN 'c' THEN 'CASCADE' WHEN 'n' THEN 'SET NULL'
                          WHEN 'a' THEN 'NO ACTION' WHEN 'r' THEN 'RESTRICT' ELSE c.confdeltype::text END AS on_delete
FROM pg_constraint c
JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
WHERE c.contype = 'f' AND c.confrelid = 'users'::regclass
ORDER BY 1, 2;

-- ---------------------------------------------------------------------------------------------
-- 3. PREVIEW: what this user has, per table
-- ---------------------------------------------------------------------------------------------
\echo
\echo '== PREVIEW: rows belonging to this user'
SELECT 'users'                                AS "table", count(*) AS rows FROM users WHERE id = :'uid'
UNION ALL SELECT 'users.push_token (set)',     count(*) FROM users WHERE id = :'uid' AND push_token IS NOT NULL
UNION ALL SELECT 'bills',                      count(*) FROM bills WHERE user_id = :'uid'
UNION ALL SELECT 'line_items',                 count(*) FROM line_items li JOIN bills b ON b.id = li.bill_id WHERE b.user_id = :'uid'
UNION ALL SELECT 'item_feedback',              count(*) FROM item_feedback f
                                                WHERE f.user_id = :'uid'
                                                   OR f.line_item_id IN (SELECT li.id FROM line_items li JOIN bills b ON b.id = li.bill_id WHERE b.user_id = :'uid')
UNION ALL SELECT 'shopping_lists',             count(*) FROM shopping_lists WHERE user_id = :'uid'
UNION ALL SELECT 'shopping_items',             count(*) FROM shopping_items si JOIN shopping_lists sl ON sl.id = si.list_id WHERE sl.user_id = :'uid'
UNION ALL SELECT 'pantry_memory',              count(*) FROM pantry_memory WHERE user_id = :'uid'
UNION ALL SELECT 'budget_alert_log',           count(*) FROM budget_alert_log WHERE user_id = :'uid'
UNION ALL SELECT 'weekly_coach_message',       count(*) FROM weekly_coach_message WHERE user_id = :'uid'
UNION ALL SELECT 'referral (as referrer)',     count(*) FROM referral WHERE referrer_id = :'uid'
UNION ALL SELECT 'referral (as referee)',      count(*) FROM referral WHERE referee_id = :'uid'
UNION ALL SELECT 'admin_audit_log (as target) - KEPT', count(*) FROM admin_audit_log WHERE target_user_id = :'uid'
UNION ALL SELECT 'admin_audit_log (as admin) - KEPT, admin_id -> NULL', count(*) FROM admin_audit_log WHERE admin_id = :'uid';

\echo
\echo '== Other users whose referral rows involve this user (their counts will change)'
SELECT count(DISTINCT CASE WHEN referrer_id = :'uid' THEN referee_id ELSE referrer_id END) AS other_users_affected
FROM referral WHERE referrer_id = :'uid' OR referee_id = :'uid';

-- ---------------------------------------------------------------------------------------------
-- 4. DELETE, children before parents, only rows for this user id. Counts go to a temp table.
--    (The FKs would cascade from users anyway; deleting explicitly gives an exact count per
--    table and still works if a cascade is ever changed to RESTRICT.)
-- ---------------------------------------------------------------------------------------------
CREATE TEMP TABLE deleted_summary (step int, "table" text, rows bigint) ON COMMIT DROP;

-- 4.1 feedback given by this user, plus any feedback attached to this user's line items
WITH d AS (
  DELETE FROM item_feedback
  WHERE user_id = :'uid'
     OR line_item_id IN (SELECT li.id FROM line_items li JOIN bills b ON b.id = li.bill_id WHERE b.user_id = :'uid')
  RETURNING 1)
INSERT INTO deleted_summary SELECT 1, 'item_feedback', count(*) FROM d;

-- 4.2 line items of this user's bills
WITH d AS (
  DELETE FROM line_items WHERE bill_id IN (SELECT id FROM bills WHERE user_id = :'uid') RETURNING 1)
INSERT INTO deleted_summary SELECT 2, 'line_items', count(*) FROM d;

-- 4.3 bills
WITH d AS (DELETE FROM bills WHERE user_id = :'uid' RETURNING 1)
INSERT INTO deleted_summary SELECT 3, 'bills', count(*) FROM d;

-- 4.4 items of this user's shopping lists
WITH d AS (
  DELETE FROM shopping_items WHERE list_id IN (SELECT id FROM shopping_lists WHERE user_id = :'uid') RETURNING 1)
INSERT INTO deleted_summary SELECT 4, 'shopping_items', count(*) FROM d;

-- 4.5 shopping lists
WITH d AS (DELETE FROM shopping_lists WHERE user_id = :'uid' RETURNING 1)
INSERT INTO deleted_summary SELECT 5, 'shopping_lists', count(*) FROM d;

-- 4.6 pantry
WITH d AS (DELETE FROM pantry_memory WHERE user_id = :'uid' RETURNING 1)
INSERT INTO deleted_summary SELECT 6, 'pantry_memory', count(*) FROM d;

-- 4.7 budget alert dedupe log
WITH d AS (DELETE FROM budget_alert_log WHERE user_id = :'uid' RETURNING 1)
INSERT INTO deleted_summary SELECT 7, 'budget_alert_log', count(*) FROM d;

-- 4.8 weekly coach notes
WITH d AS (DELETE FROM weekly_coach_message WHERE user_id = :'uid' RETURNING 1)
INSERT INTO deleted_summary SELECT 8, 'weekly_coach_message', count(*) FROM d;

-- 4.9 referrals where this user is referrer OR referee.
--     !! This changes ANOTHER user's referral history: an inviter loses this QUALIFIED row from
--     their qualified count (the Pro days already added to their referral_pro_until are NOT taken
--     back), and a friend this user invited loses the PENDING/QUALIFIED row that recorded who
--     invited them. Fine for a test user; for a real user, decide this deliberately first.
WITH d AS (DELETE FROM referral WHERE referrer_id = :'uid' OR referee_id = :'uid' RETURNING 1)
INSERT INTO deleted_summary SELECT 9, 'referral', count(*) FROM d;

-- 4.10 admin_audit_log: deliberately NOT deleted.
--     * Rows where this user is the TARGET stay. target_user_id has no foreign key on purpose
--       (V16: "the log must outlive the target"); the audit trail of support actions (grants,
--       revokes, lookups) is only trustworthy if deleting an account can't erase it. The row keeps
--       only the bare UUID, which no longer resolves to anyone once the user is gone, and its
--       details text never contains phone numbers or amounts (AdminAuditService rule).
--     * Rows WRITTEN BY this user as an admin stay too; the FK sets admin_id to NULL (step 4.11).
INSERT INTO deleted_summary SELECT 10, 'admin_audit_log (kept)', 0;

-- 4.11 the user row itself (push token, preferences, subscription/referral dates go with it).
--      ON DELETE SET NULL on admin_audit_log.admin_id fires here.
WITH d AS (DELETE FROM users WHERE id = :'uid' RETURNING 1)
INSERT INTO deleted_summary SELECT 11, 'users', count(*) FROM d;

\echo
\echo '== Rows deleted per table (inside the transaction)'
SELECT "table", rows FROM deleted_summary ORDER BY step;

\echo
\echo '== Check: anything left that still references this user id? (all must be 0)'
SELECT (SELECT count(*) FROM users WHERE id = :'uid')                                   AS users,
       (SELECT count(*) FROM bills WHERE user_id = :'uid')                              AS bills,
       (SELECT count(*) FROM shopping_lists WHERE user_id = :'uid')                     AS shopping_lists,
       (SELECT count(*) FROM pantry_memory WHERE user_id = :'uid')                      AS pantry_memory,
       (SELECT count(*) FROM budget_alert_log WHERE user_id = :'uid')                   AS budget_alert_log,
       (SELECT count(*) FROM weekly_coach_message WHERE user_id = :'uid')               AS weekly_coach_message,
       (SELECT count(*) FROM item_feedback WHERE user_id = :'uid')                      AS item_feedback,
       (SELECT count(*) FROM referral WHERE referrer_id = :'uid' OR referee_id = :'uid') AS referral,
       (SELECT count(*) FROM admin_audit_log WHERE admin_id = :'uid')                   AS audit_as_admin;

-- =============================================================================================
-- **********  CHANGE THE LINE BELOW TO  COMMIT;  ONLY AFTER READING THE PREVIEW ABOVE  **********
-- **********  (do it in a COPY of this file; the committed version must keep ROLLBACK) **********
-- =============================================================================================
ROLLBACK;
-- COMMIT;

\echo
\echo 'Transaction ended (ROLLBACK unless you changed it). Not handled here, delete separately if needed:'
\echo '  - Supabase Auth: the phone-auth user record (Supabase dashboard -> Authentication -> Users)'
\echo '  - RevenueCat: the customer with this app_user_id (dashboard -> Customers -> delete)'
\echo '  - Mixpanel: the profile/events for this distinct_id (Mixpanel data deletion request)'
