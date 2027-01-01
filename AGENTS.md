# AGENTS.md — PodFlow 工作規則

個人自用 Android Podcast 播放器。最簡單、成熟、免費方案優先；
避免企業級架構、過度抽象、非必要文件、後端、登入與雲端同步。

## 現況（2027-01-02）

- 已發布固定簽章版（GitHub Release v1.0.1 起），實機冒煙通過。
- 推 `main` 由 GitHub Actions 自動跑測試、簽署建置、發布 Release；
  App 設定頁「檢查更新」查 Release 比版本下載安裝。
- 只聽公開 HTTPS 節目，不開私有 IP／localhost／純 HTTP 後門。
- OPML 只保訂閱清單，不保逐集進度。

## 讀取順序

1. `docs/SDD.md`（唯一有效規格，修訂紀錄在文末）
2. `docs/ARCHITECTURE.md`、`docs/DATABASE.md`
3. `docs/DECISIONS.md`（ADR；RevB/RevC 同號引用須註明版本）
4. `docs/PENDING_DECISIONS.md`（真正未決事項）
5. `docs/RELEASE_CHECKLIST.md`（簽章金鑰保管與發布）

## 規則

- 一般技術選型、重構、相容性修復、測試方法由 Agent 自行決定。
- 僅四類需人工確認：不可逆刪除使用者資料、重大資安/隱私風險、
  額外付費、無法自行判斷的重大架構決策。
- 測試誠實：未執行標 `NOT RUN/BLOCKED`，不得假稱 PASS。
- 簽章金鑰與密碼只存本機與 GitHub Secrets，永不進 repo、不貼進對話。
- 推送、合併、發布依 Gavin 當次授權；文件-only 變更合併 main 會觸發
  Actions 發新 Release，合併時機先確認。
- 元件選用須非紅供應鏈，新增依賴前查證來源並說明理由。
