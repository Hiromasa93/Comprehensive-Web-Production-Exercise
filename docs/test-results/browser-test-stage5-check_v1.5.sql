-- KAWATELIER 第5段階（No.46～53）MySQL taskapp。A5:SQL Mk-2で各SELECTを1行ずつ実行。
-- 時刻は同じタイムゾーンで比較。実列は秒精度なので小数6桁は000000。
-- No.51で編集URLと⑥のIDが一致し、9および既存IDと異なることを確認する。
-- ⑦と⑪の NULL をそれぞれ記録した別講座IDの数字に置換する。最大IDから推測しない。
-- ① 主講座名。No.46前に1件、No.48後は0件。IDは②でも照合。
SELECT id, title, summary, tools_and_materials, cutting_instructions, publication_status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at, DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') AS updated_at FROM taskapp.courses WHERE title = '通しテスト02｜革のコインケース';
-- ② 固定ID。No.46表示中、No.47キャンセル後も同じ1行。No.48直後、No.49は0行。
SELECT id, title, summary, tools_and_materials, cutting_instructions, publication_status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at, DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') AS updated_at FROM taskapp.courses WHERE id = 9;
-- ③ No.46前・表示中・No.47後で状態と両日時が不変。
SELECT id, publication_status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at, DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') AS updated_at FROM taskapp.courses WHERE id = 9;
-- ④ 全件・公開・非公開。No.46～47は6/2/4、48～49は5/2/3、50～51は6/2/4、52～53は5/2/3。
SELECT COUNT(*) AS total_count, COUNT(CASE WHEN publication_status = 'PUBLIC' THEN 1 END) AS public_count, COUNT(CASE WHEN publication_status = 'PRIVATE' THEN 1 END) AS private_count FROM taskapp.courses;
-- ⑤ No.46前、49、50、53。公開一覧はID 8、6の順で内容も不変。詳細の404はブラウザで確認。
SELECT id, title, summary, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at FROM taskapp.courses WHERE publication_status = 'PUBLIC' ORDER BY created_at DESC, id DESC;
-- ⑥ No.50直前は0行。下書き登録後は非公開1行で任意3項目が空。No.52後は0行。
SELECT id, title, summary, tools_and_materials, cutting_instructions, publication_status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at, DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') AS updated_at FROM taskapp.courses WHERE title = '通しテスト03｜未公開下書き削除確認用';
-- ⑦ NULLをNo.51の実IDに置換してから実行。削除前1行を必ず確認し、同じIDでNo.52後は0行。
SELECT id, title, summary, tools_and_materials, cutting_instructions, publication_status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at, DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') AS updated_at FROM taskapp.courses WHERE id = NULL;
-- ⑧ 両講座名。No.48直後、No.52～53は0行。固定IDによる確認も行う。
SELECT id, title, summary, tools_and_materials, cutting_instructions, publication_status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at, DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') AS updated_at FROM taskapp.courses WHERE title IN ('通しテスト02｜革のコインケース', '通しテスト03｜未公開下書き削除確認用');
-- ⑨ 比較用。No.46前、48後、52後、53終了時もID 6の全項目が不変。
SELECT id, title, summary, tools_and_materials, cutting_instructions, publication_status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at, DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') AS updated_at FROM taskapp.courses WHERE id = 6;
-- ⑩ No.46前に結果を控える。No.48、50、52後と53終了時に既存5行の全項目を照合。
SELECT id, title, summary, tools_and_materials, cutting_instructions, publication_status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at, DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') AS updated_at FROM taskapp.courses ORDER BY created_at DESC, id DESC;
-- ⑪ NULLをNo.51の実IDに置換。No.51は0と1、No.52～53は両方0。未設定・主講座と同じIDなら別講座件数はNULL。
SELECT (SELECT COUNT(*) FROM taskapp.courses WHERE id = 9) AS main_remaining, other_id, CASE WHEN other_id > 0 AND other_id <> 9 THEN (SELECT COUNT(*) FROM taskapp.courses WHERE id = other_id) END AS other_remaining FROM (SELECT NULL AS other_id) AS recorded;
