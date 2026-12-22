-- KAWATELIER ブラウザ通しテスト v1.5　A5:SQL Mk-2 照合用
-- 127.0.0.1:3307 に接続し、1文ずつ実行する。結果のユーザー情報は共有しない。
-- 毎回最新の値を参照できる接続を使う。①のDB名が taskapp 以外なら接続を見直す。
-- ① 接続中のDB・認証されたユーザー・MySQLバージョン・UTCからの時差（分）
SELECT DATABASE() AS current_db, CURRENT_USER() AS current_account,
       VERSION() AS mysql_version, @@session.time_zone AS session_zone,
       TIMESTAMPDIFF(MINUTE, UTC_TIMESTAMP(), NOW()) AS utc_offset_minutes;

-- ② 開始前とNo.02～06の各操作後に総数を比較。No.07で非公開が1件だけ増える。
SELECT COUNT(*) AS total_count,
       COUNT(CASE WHEN publication_status = 'PUBLIC' THEN 1 END) AS public_count,
       COUNT(CASE WHEN publication_status = 'PRIVATE' THEN 1 END) AS private_count
FROM taskapp.courses;

-- ③ 既存講座の基準。ID順で新規行や既存行の状態・日時の差を見る。
SELECT id, title, publication_status, created_at, updated_at
FROM taskapp.courses
ORDER BY id;

-- ④ 開始前とNo.06までは0行。No.07後は主講座だけ1行。別講座の登録前にも照合。
SELECT id, title, publication_status, created_at, updated_at
FROM taskapp.courses
WHERE title IN ('通しテスト02｜革のコインケース', '通しテスト03｜未公開下書き削除確認用')
ORDER BY id;

-- ⑤ No.02とNo.03の各回で②③と併用。空文字・半角／全角空白・改行だけの行とNULLを検出。
SELECT id, title, publication_status, created_at, updated_at
FROM taskapp.courses
WHERE title IS NULL OR NOT REGEXP_LIKE(title, '[^[:space:]　]')
ORDER BY id;

-- ⑥ 主講座名で全項目を確認。No.04～06は0行、No.07後は1行。IDを編集URLと照合する。
SELECT id, title, summary, tools_and_materials, cutting_instructions,
       publication_status, created_at, updated_at
FROM taskapp.courses
WHERE title = '通しテスト02｜革のコインケース'
ORDER BY id;

-- ⑦ 主講座。No.09で編集URLから取得した実際の数値IDに、下の NULL だけを置き換える。
-- 置換前は0行。No.11～14は保存行と両日時が不変、No.15では同じID・登録日時のまま保存。
SELECT id, title, summary, tools_and_materials, cutting_instructions,
       publication_status, created_at, updated_at
FROM taskapp.courses
WHERE id = NULL;

-- ⑧ No.10の比較専用。ID 6 は参照だけ。状態の変化も検出するためIDだけで取得する。
SELECT id, title, summary, tools_and_materials, cutting_instructions,
       publication_status, created_at, updated_at
FROM taskapp.courses
WHERE id = 6;

-- ⑨ No.08で受講者向け一覧と照合。公開・非公開の切り替え後も同じ文を使用する。
SELECT id, title, summary
FROM taskapp.courses
WHERE publication_status = 'PUBLIC'
ORDER BY created_at DESC, id DESC;

-- ⑩ 管理一覧の既定順。登録日時が同じなら大きいIDが先。更新日時は並び替えに使わない。
SELECT id, title, publication_status, created_at, updated_at
FROM taskapp.courses
ORDER BY created_at DESC, id DESC;
