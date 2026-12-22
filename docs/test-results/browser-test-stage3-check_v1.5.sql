-- KAWATELIER 第3段階 No.26～34／MySQL 8.0／taskapp／主講座ID 9・比較用ID 6
-- A5:SQL Mk-2で各SELECT行を丸ごとコピーし、最新の保存値が読める接続で実行する。
-- No.26開始前：①～⑦を控える。非公開・4項目あり。Aで確認を開いたらNo.28まで閉じず再読み込みもしない。
-- No.27保存直後：Bで概要を空にして保存。①②③を新しい比較基準にする。登録日時は不変。
-- No.28公開拒否後：Aで変更を要求した後、①～④を確認。No.27直後の行と更新日時まで一致し、④は0件。
-- No.29 DB再確認：Bを再読み込み。①～⑤でNo.27の保存行と照合し、受講者側の一覧にID 9がないことを確認。
-- No.30復旧保存直後：古いAを閉じ、管理一覧から開き直して保存用の概要を復元。①～④を控える。まだ非公開。
-- No.31公開確定直後：①～⑥を照合。No.30から変わる列は公開状態と更新日時だけ。④は1件。
-- No.32・34：⑤で受講者一覧と照合。No.33受講者向け詳細表示時：①②④でID、保存済み4項目、公開状態を照合し、URLを記録する。
-- 終了時に⑥⑦で総数と比較用講座の不変を確認。日時は同じ時間帯で比較する。実列は秒精度のため小数6桁は000000。

-- ① 主講座の保存済み全項目
SELECT id, title, summary, tools_and_materials, cutting_instructions, publication_status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at, DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') AS updated_at FROM taskapp.courses WHERE id = 9;

-- ② 公開状態・登録日時・更新日時・UTCからの時差（分）
SELECT id, publication_status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at, DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') AS updated_at, TIMESTAMPDIFF(MINUTE, UTC_TIMESTAMP(), NOW()) AS utc_offset_minutes FROM taskapp.courses WHERE id = 9;

-- ③ 概要の保存形式と文字数。NULLなら文字数もNULL、空文字なら0。No.27～29は空、No.30以降は元の文。
SELECT id, summary, CASE WHEN summary IS NULL THEN 'NULL' WHEN CHAR_LENGTH(summary) = 0 THEN '空文字' WHEN NOT REGEXP_LIKE(summary, '[^[:space:]　]') THEN '空白のみ' ELSE '入力あり' END AS summary_state, CHAR_LENGTH(summary) AS char_count FROM taskapp.courses WHERE id = 9;

-- ④ 受講者向け一覧の抽出条件に主講座が一致する件数。0件のときも①で行の存在を確認する。
SELECT COUNT(*) AS public_matches FROM taskapp.courses WHERE id = 9 AND publication_status = 'PUBLIC';

-- ⑤ 公開講座一覧の表示順。登録日時の降順、同時刻はIDの降順。
SELECT id, title, summary, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at FROM taskapp.courses WHERE publication_status = 'PUBLIC' ORDER BY created_at DESC, id DESC;

-- ⑥ 総数・公開中・非公開。公開前は6・2・4、公開成功後は6・3・3の想定。
SELECT COUNT(*) AS total_count, COUNT(CASE WHEN publication_status = 'PUBLIC' THEN 1 END) AS public_count, COUNT(CASE WHEN publication_status = 'PRIVATE' THEN 1 END) AS private_count FROM taskapp.courses;

-- ⑦ 比較用講座の保存内容。公開状態を含めて開始時と同じであること。
SELECT id, title, summary, tools_and_materials, cutting_instructions, publication_status, DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s.%f') AS created_at, DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s.%f') AS updated_at FROM taskapp.courses WHERE id = 6;
