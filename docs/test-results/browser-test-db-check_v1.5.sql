-- KAWATELIER DB照合用SQL v1.5 / MySQL 8.0
-- A5:SQL Mk-2等で対象の文を選んで実行。同じ接続を保つ。
-- A1→A2→A3の順で確認してから対象セクションを使う。
-- 観測した行をブラウザ操作の前後で比較する。DBの内容・構造は変更しない。

-- A1 接続の確認。接続プロファイルの宛先と、以下のサーバー・DB情報を照合する。
SELECT DATABASE() AS connected_schema, @@hostname AS server_host, @@port AS server_internal_port, VERSION() AS mysql_version, CONNECTION_ID() AS connection_id, @@session.time_zone AS session_time_zone, TIMESTAMPDIFF(MINUTE, UTC_TIMESTAMP(), NOW()) AS utc_offset_minutes, @@character_set_connection AS connection_charset, @@collation_connection AS connection_collation, @@sql_mode AS sql_mode;

-- A2 テスト開始時に設定。確認したDB名、今回の主講座名、別講座名だけを必要に応じて指定。
-- IDは登録後に付与された実値を使用。数値は引用符なしで、未確定の項目はNULLのまま。
-- A1と設定値の照合前は connection_confirmed をNULLにしておく。下の1にする文は照合後に単独で実行。
SET @kc_schema = NULL, @kc_connection_confirmed = NULL, @kc_main_id = NULL, @kc_other_id = NULL, @kc_compare_id = NULL, @kc_main_title = NULL, @kc_other_title = NULL, @kc_target = NULL;
SET @kc_before_delete = NULL;
SET @kc_connection_confirmed = 1;

-- A3 DB名・スキーマ・入力値を再確認。接続・DBの変更時は A1 からやり直す。
SELECT DATABASE() AS connected_schema, @kc_schema AS expected_schema, CASE WHEN @kc_connection_confirmed = 1 AND BINARY DATABASE() = BINARY @kc_schema THEN 'CONFIRMED' ELSE 'CHECK_CONNECTION' END AS connection_status, @kc_main_id AS main_id, @kc_main_title AS main_title, @kc_other_id AS other_id, @kc_other_title AS other_title, @kc_compare_id AS comparison_id;
SELECT column_name, column_type, is_nullable, datetime_precision, character_set_name, collation_name FROM information_schema.columns WHERE @kc_connection_confirmed = 1 AND BINARY DATABASE() = BINARY @kc_schema AND table_schema = DATABASE() AND table_name = 'courses' ORDER BY ordinal_position;

-- B 開始前および状態変更前後。件数は読み取った初期値を基準にし、旧テストの件数を前提にしない。
SELECT COUNT(*) AS total_count, COUNT(CASE WHEN publication_status = 'PUBLIC' THEN 1 END) AS public_count, COUNT(CASE WHEN publication_status = 'PRIVATE' THEN 1 END) AS private_count, COUNT(CASE WHEN publication_status NOT IN ('PUBLIC','PRIVATE') OR publication_status IS NULL THEN 1 END) AS unexpected_status_count FROM courses WHERE @kc_connection_confirmed = 1 AND BINARY DATABASE() = BINARY @kc_schema HAVING @kc_connection_confirmed = 1 AND BINARY DATABASE() = BINARY @kc_schema;
-- 主・別の講座名が未設定なら件数はNULL。列の照合順序と、UTF-8での厳密一致を別々に表示する。
WITH names AS (SELECT 'main' AS role_name, @kc_main_title AS input_title UNION ALL SELECT 'other', @kc_other_title), matches AS (SELECT n.role_name, n.input_title, COUNT(c.id) AS collation_matches, COUNT(CASE WHEN CAST(c.title AS BINARY) = CAST(CONVERT(n.input_title USING utf8mb4) AS BINARY) THEN 1 END) AS exact_matches FROM names n LEFT JOIN courses c ON c.title = CONVERT(n.input_title USING utf8mb4) WHERE @kc_connection_confirmed = 1 AND BINARY DATABASE() = BINARY @kc_schema GROUP BY n.role_name, n.input_title)
SELECT role_name, input_title, IF(input_title IS NULL OR OCTET_LENGTH(input_title)=0, NULL, collation_matches) AS collation_matches, IF(input_title IS NULL OR OCTET_LENGTH(input_title)=0, NULL, exact_matches) AS exact_matches, CASE WHEN input_title IS NULL OR OCTET_LENGTH(input_title)=0 THEN 'TITLE_UNSET' WHEN collation_matches=0 THEN 'NO_MATCH' WHEN collation_matches>1 THEN 'MULTIPLE_MATCHES' WHEN exact_matches=0 THEN 'COLLATION_ONLY' ELSE 'ONE_EXACT_MATCH' END AS title_status FROM matches ORDER BY role_name;
SELECT id, title, summary, tools_and_materials, cutting_instructions, publication_status, created_at, updated_at FROM courses WHERE @kc_connection_confirmed = 1 AND BINARY DATABASE() = BINARY @kc_schema AND ((@kc_main_title IS NOT NULL AND OCTET_LENGTH(@kc_main_title)>0 AND title=CONVERT(@kc_main_title USING utf8mb4)) OR (@kc_other_title IS NOT NULL AND OCTET_LENGTH(@kc_other_title)>0 AND title=CONVERT(@kc_other_title USING utf8mb4))) ORDER BY id;
-- 講座名未入力が拒否された後、開始前と総数・ID、および異常な講座名の有無を比較する。
SELECT id, title, HEX(title) AS title_hex FROM courses WHERE @kc_connection_confirmed = 1 AND BINARY DATABASE() = BINARY @kc_schema AND (title IS NULL OR NOT REGEXP_LIKE(title,'[^[:space:]　]','c')) ORDER BY id;

-- C 登録・編集。A2の実IDを設定した後に実行。未設定、不存在、存在を区別する。
WITH ids AS (SELECT 'main' AS role_name, @kc_main_id AS selected_id UNION ALL SELECT 'other', @kc_other_id UNION ALL SELECT 'comparison', @kc_compare_id)
SELECT i.role_name, i.selected_id, CASE WHEN i.selected_id IS NULL OR i.selected_id<=0 THEN 'ID_UNSET_OR_INVALID' WHEN c.id IS NULL THEN 'NOT_FOUND' ELSE 'FOUND' END AS row_status, c.* FROM ids i LEFT JOIN courses c ON c.id=i.selected_id AND i.selected_id>0 WHERE @kc_connection_confirmed = 1 AND BINARY DATABASE() = BINARY @kc_schema ORDER BY i.role_name;
-- 文字列を調べる対象を main または other に変更し、このSETと次の文を実行する。
SET @kc_target = NULL;
WITH selected_course AS (SELECT * FROM courses WHERE @kc_connection_confirmed = 1 AND BINARY DATABASE() = BINARY @kc_schema AND id=CASE @kc_target WHEN 'main' THEN @kc_main_id WHEN 'other' THEN @kc_other_id END AND id>0),
fields AS (SELECT 'title' AS field_name,title AS field_value FROM selected_course UNION ALL SELECT 'summary',summary FROM selected_course UNION ALL SELECT 'tools_and_materials',tools_and_materials FROM selected_course UNION ALL SELECT 'cutting_instructions',cutting_instructions FROM selected_course)
SELECT field_name, field_value, CASE WHEN field_value IS NULL THEN 'NULL' WHEN OCTET_LENGTH(field_value)=0 THEN 'EMPTY' WHEN NOT REGEXP_LIKE(field_value,'[^ ]','c') THEN 'ASCII_SPACES' WHEN NOT REGEXP_LIKE(field_value,'[^　]','c') THEN 'FULL_WIDTH_SPACES' WHEN OCTET_LENGTH(REPLACE(REPLACE(field_value,CHAR(13),''),CHAR(10),''))=0 THEN 'NEWLINES' WHEN NOT REGEXP_LIKE(field_value,'[^[:space:]　]','c') THEN 'MIXED_OR_OTHER_WHITESPACE' ELSE 'TEXT' END AS stored_state, CHAR_LENGTH(field_value) AS characters, OCTET_LENGTH(field_value) AS bytes, HEX(field_value) AS content_hex FROM fields;

-- D 公開前後・拒否時。確認ダイアログの前と確定・拒否の後で C の行と B の件数を比較する。
-- 公開中の編集拒否も C で比較。D の公開一覧条件・順序は Mapper と同じ。
SELECT id, title, publication_status, created_at, updated_at FROM courses WHERE @kc_connection_confirmed = 1 AND BINARY DATABASE() = BINARY @kc_schema ORDER BY created_at DESC,id DESC;
SELECT id, title, summary, tools_and_materials, cutting_instructions, publication_status, created_at, updated_at FROM courses WHERE @kc_connection_confirmed = 1 AND BINARY DATABASE() = BINARY @kc_schema AND publication_status='PUBLIC' ORDER BY created_at DESC,id DESC;

-- E 非公開化と保存値の照合。対象を C で main または other にし、保存済み・未保存の期待概要を設定。
-- 両方とも未設定が既定。明示的にNULLを期待する場合も、対応する has フラグを1にする。
-- 他の3項目の厳密一致は C の content_hex とNULL表示を、操作前後で列ごとに比較する。
SET @kc_has_expected_summary = NULL, @kc_expected_summary = NULL, @kc_has_unsaved_summary = NULL, @kc_unsaved_summary = NULL;
SELECT id, publication_status, updated_at, IF(@kc_has_expected_summary=1, CAST(summary AS BINARY) <=> CAST(CONVERT(@kc_expected_summary USING utf8mb4) AS BINARY), NULL) AS matches_expected_summary, IF(@kc_has_unsaved_summary=1, CAST(summary AS BINARY) <=> CAST(CONVERT(@kc_unsaved_summary USING utf8mb4) AS BINARY), NULL) AS matches_unsaved_summary FROM courses WHERE @kc_connection_confirmed = 1 AND BINARY DATABASE() = BINARY @kc_schema AND id=CASE @kc_target WHEN 'main' THEN @kc_main_id WHEN 'other' THEN @kc_other_id END AND id>0;

-- F 削除前。Cで同じIDと講座名を確認し、BとHの結果を控える。
-- このSETは削除の操作前に一度だけ実行。対象・接続を変えたときは基準を取り直す。
SET @kc_before_delete = (SELECT JSON_OBJECT('id', CAST(id AS CHAR), 'role', @kc_target, 'title', title, 'status', publication_status, 'schema', DATABASE(), 'connection', CONNECTION_ID(), 'total', (SELECT COUNT(*) FROM courses)) FROM courses WHERE @kc_connection_confirmed = 1 AND BINARY DATABASE() = BINARY @kc_schema AND id=CASE @kc_target WHEN 'main' THEN @kc_main_id WHEN 'other' THEN @kc_other_id END AND id>0);
SELECT @kc_before_delete AS recorded_before_delete;

-- G 削除後。Fを再実行せず、同じ接続・対象・実IDで実行する。
-- 候補結果はDB観測。最終判定にはブラウザの案内と H の他の行の照合も必要。
WITH state AS (
 SELECT CASE @kc_target WHEN 'main' THEN @kc_main_id WHEN 'other' THEN @kc_other_id END AS target_id,
 JSON_UNQUOTE(JSON_EXTRACT(@kc_before_delete,'$.status')) AS before_status,
 CAST(JSON_UNQUOTE(JSON_EXTRACT(@kc_before_delete,'$.total')) AS UNSIGNED) AS before_total,
 CASE WHEN @kc_connection_confirmed = 1 AND BINARY DATABASE() = BINARY @kc_schema
  AND JSON_UNQUOTE(JSON_EXTRACT(@kc_before_delete,'$.connection'))=CAST(CONNECTION_ID() AS CHAR)
  AND BINARY JSON_UNQUOTE(JSON_EXTRACT(@kc_before_delete,'$.schema'))=BINARY DATABASE()
  AND JSON_UNQUOTE(JSON_EXTRACT(@kc_before_delete,'$.role'))=@kc_target
  AND JSON_UNQUOTE(JSON_EXTRACT(@kc_before_delete,'$.id'))=CAST(CASE @kc_target WHEN 'main' THEN @kc_main_id WHEN 'other' THEN @kc_other_id END AS CHAR)
 THEN 1 ELSE 0 END AS baseline_valid
), observation AS (
 SELECT state.*, (SELECT COUNT(*) FROM courses WHERE id=state.target_id) AS remaining,
 (SELECT COUNT(*) FROM courses WHERE publication_status='PUBLIC' AND id=state.target_id) AS remaining_public,
 (SELECT COUNT(*) FROM courses) AS total_now FROM state
)
SELECT target_id, IF(baseline_valid=1,before_status,NULL) AS before_status, IF(baseline_valid=1,before_total,NULL) AS before_total, IF(baseline_valid=1,total_now,NULL) AS total_now, IF(baseline_valid=1,remaining,NULL) AS remaining, IF(baseline_valid=1,remaining_public,NULL) AS remaining_public,
 CASE WHEN baseline_valid=0 THEN 'CHECK_BASELINE'
 WHEN before_status='PUBLIC' AND remaining_public=1 AND total_now=before_total THEN 'PUBLIC_ROW_RETAINED'
 WHEN before_status='PRIVATE' AND remaining=0 AND total_now=before_total-1 THEN 'PRIVATE_ROW_ABSENT_COUNT_DECREASED'
 ELSE 'REVIEW_DIFFERENCE' END AS observation
FROM observation;

-- H 比較対象・他の講座への影響。操作前後で全行を保存し、同じIDを同じ時間帯で照合する。
-- 比較用IDの行は C にも表示。Hでは本来変化しない行の全項目・両日時を確認する。
SELECT id, title, summary, tools_and_materials, cutting_instructions, publication_status, created_at, updated_at, HEX(title) AS title_hex, HEX(summary) AS summary_hex, HEX(tools_and_materials) AS tools_hex, HEX(cutting_instructions) AS cutting_hex FROM courses WHERE @kc_connection_confirmed = 1 AND BINARY DATABASE() = BINARY @kc_schema ORDER BY id;
