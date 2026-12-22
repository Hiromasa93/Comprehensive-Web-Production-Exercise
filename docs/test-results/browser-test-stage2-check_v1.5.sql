-- KAWATELIER 第2段階 No.16～25／MySQL 8.0／taskapp／主講座ID 9
-- A5:SQL Mk-2では各SELECT行だけを丸ごとコピーして実行する。日時は同じ接続・時間帯で比較する。
-- ① 保存済み全項目。No.16開始前、No.18・22保存直後の3時点で基準を取り直す。
SELECT id, title, summary, tools_and_materials, cutting_instructions, publication_status, created_at, updated_at FROM taskapp.courses WHERE id = 9;

-- ② 任意3項目の入力状態。No.16は概要のみ未入力、No.18保存後は全て未入力、No.22保存後は全て入力済み。
SELECT id, CASE WHEN summary IS NULL OR NOT REGEXP_LIKE(summary, '[^[:space:]　]') THEN '未入力' ELSE '入力済み' END AS summary_state, CASE WHEN tools_and_materials IS NULL OR NOT REGEXP_LIKE(tools_and_materials, '[^[:space:]　]') THEN '未入力' ELSE '入力済み' END AS tools_and_materials_state, CASE WHEN cutting_instructions IS NULL OR NOT REGEXP_LIKE(cutting_instructions, '[^[:space:]　]') THEN '未入力' ELSE '入力済み' END AS cutting_instructions_state FROM taskapp.courses WHERE id = 9;

-- ③ 各欄の実際の保存形式。No.18の確認画面と保存後を区別する。空文字は0文字、NULLは文字数もNULL。
-- 16進表記では半角空白は20、全角空白はE38080、改行は0Aまたは0D0A。空白混在時も照合できる。
SELECT field_name, CASE WHEN val IS NULL THEN 'NULL' WHEN CHAR_LENGTH(val) = 0 THEN '空文字' WHEN REGEXP_LIKE(val, '[^[:space:]　]') THEN '入力あり' WHEN CHAR_LENGTH(REPLACE(REPLACE(val, CHAR(13), ''), CHAR(10), '')) = 0 THEN '改行のみ' WHEN INSTR(val, CHAR(10)) > 0 OR INSTR(val, CHAR(13)) > 0 THEN '空白と改行' WHEN CHAR_LENGTH(REPLACE(val, ' ', '')) = 0 THEN '半角空白のみ' WHEN CHAR_LENGTH(REPLACE(val, '　', '')) = 0 THEN '全角空白のみ' ELSE 'その他の空白・混在' END AS stored_state, CHAR_LENGTH(val) AS char_count, HEX(val) AS hex_value FROM (SELECT 'summary' AS field_name, summary AS val FROM taskapp.courses WHERE id = 9 UNION ALL SELECT 'tools_and_materials' AS field_name, tools_and_materials AS val FROM taskapp.courses WHERE id = 9 UNION ALL SELECT 'cutting_instructions' AS field_name, cutting_instructions AS val FROM taskapp.courses WHERE id = 9) AS fields_for_check;

-- ④ 公開状態・両日時。%f は小数6桁表示。実列の精度は秒なので末尾は000000。時差はUTCからの分数。
-- No.16～17、19～21、23～25では直近の保存時と一致すること。No.18・22の保存時だけ更新日時が変わる。
SELECT id, publication_status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at, DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') AS updated_at, TIMESTAMPDIFF(MINUTE, UTC_TIMESTAMP(), NOW()) AS utc_offset_minutes FROM taskapp.courses WHERE id = 9;

-- ⑤ 公開一覧の抽出条件で主講座が対象外か照合。第2段階は常に0件。行自体が存在することは①で確認する。
SELECT COUNT(*) AS public_matches FROM taskapp.courses WHERE id = 9 AND publication_status = 'PUBLIC';

-- ⑥ 開始前とNo.25のキャンセル後。開始前は全6件、公開2件、非公開4件。
SELECT COUNT(*) AS total_count, COUNT(CASE WHEN publication_status = 'PUBLIC' THEN 1 END) AS public_count, COUNT(CASE WHEN publication_status = 'PRIVATE' THEN 1 END) AS private_count FROM taskapp.courses;
