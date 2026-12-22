-- KAWATELIER 第4段階 No.35～45 ／ MySQL 8.0 taskapp ／ 主講座ID 9・比較用ID 6
-- A5:SQL Mk-2で各SELECTを1行ずつコピーして実行。最新値が見える接続で、同じ時間帯の値を比較する。
-- No.35開始前：①～⑥と⑧を記録。ID 9はPUBLIC・旧概要。登録日時は以後も不変。
-- No.35入力エラー後・No.36詳細表示時：①②③④で開始前と同じ行であることを確認。
-- No.37編集確認画面表示中：①②③⑤。管理側に更新用概要が表示されても、DBと別タブの受講者側は旧概要。
-- No.38保存確定後：①②③を新たな比較基準として控える。概要と更新日時だけが変わり、PUBLICを維持。
-- No.39：④⑤で一覧と照合。詳細の4項目は①で照合する。
-- No.40非公開確認ダイアログ表示中・No.41キャンセル後：①②⑦。DBはNo.38と同じ。入力途中の文は画面で確認する。
-- No.42非公開確定後：①②④⑥⑦。No.38から状態と更新日時だけが変わり、未保存概要は反映されない。
-- No.43～45：①②⑦でNo.42の行を再確認。④⑤で公開対象外、⑥⑧で総数と比較用の不変を確認。404はブラウザで確認。
-- ① 主講座の全8項目。繰り返し取得し、各操作前後の保存行を比較する。
SELECT id, title, summary, tools_and_materials, cutting_instructions, publication_status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at, DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') AS updated_at FROM taskapp.courses WHERE id = 9;

-- ② 公開状態・登録日時・更新日時・UTCとの時差（分）。%fは小数6桁。実列は秒精度のため末尾は000000。
SELECT id, publication_status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at, DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') AS updated_at, TIMESTAMPDIFF(MINUTE, UTC_TIMESTAMP(), NOW()) AS utc_offset_minutes FROM taskapp.courses WHERE id = 9;

-- ③ 概要と文字数。旧概要と更新用概要は文字数だけで区別せず、本文も照合する。
SELECT id, summary, CASE WHEN summary IS NULL THEN 'NULL' WHEN CHAR_LENGTH(summary) = 0 THEN '空文字' WHEN NOT REGEXP_LIKE(summary, '[^[:space:]　]') THEN '空白のみ' ELSE '入力あり' END AS summary_state, CHAR_LENGTH(summary) AS char_count FROM taskapp.courses WHERE id = 9;

-- ④ 公開対象への該当件数。No.41までは1、No.42以降は0。主講座の存在は①で確認。
SELECT COUNT(*) AS public_matches FROM taskapp.courses WHERE id = 9 AND publication_status = 'PUBLIC';

-- ⑤ 公開一覧の講座名・概要・表示順。No.41までは9→8→6、非公開確定後は8→6を想定。
SELECT id, title, summary, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at FROM taskapp.courses WHERE publication_status = 'PUBLIC' ORDER BY created_at DESC, id DESC;

-- ⑥ 全件・公開・非公開。開始時は6・3・3、非公開確定後は6・2・4を想定。
SELECT COUNT(*) AS total_count, COUNT(CASE WHEN publication_status = 'PUBLIC' THEN 1 END) AS public_count, COUNT(CASE WHEN publication_status = 'PRIVATE' THEN 1 END) AS private_count FROM taskapp.courses;

-- ⑦ No.38以降の概要を厳密比較。未保存文との一致は0、更新用の保存文との一致は1が期待値。行なしは異常。
SELECT id, summary, CAST(summary AS BINARY) <=> CAST('非公開切り替え確認用の未保存概要' AS BINARY) AS matches_unsaved, CAST(summary AS BINARY) <=> CAST('革のコインケースの裁断方法を学ぶ入門講座です。' AS BINARY) AS matches_saved FROM taskapp.courses WHERE id = 9;

-- ⑧ 比較用ID 6。全項目が開始時と同じであることを確認する。
SELECT id, title, summary, tools_and_materials, cutting_instructions, publication_status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at, DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') AS updated_at FROM taskapp.courses WHERE id = 6;
