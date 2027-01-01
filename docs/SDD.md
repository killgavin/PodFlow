# Android Podcast 訂閱播放器 — 軟體設計規格書（SDD 開發基準版）

- 文件版本：v1.0 Baseline
- 日期：2026-10-23
- 狀態：已實作並發布固定簽章版（v1.0.1 起，2027-01-02 實機冒煙通過）；本文件為唯一有效規格，修訂見文末紀錄
- 目標：交由 Coding Agent 依規格自主完成 Android MVP，盡量減少人工介入

## 1. 專案目標與決策原則

建立單機、無帳號、低維護成本的 Android Podcast 訂閱播放器。透過公開 Podcast RSS 訂閱節目，取得集數、串流播放、背景播放、保存進度及離線下載。第一版不需要自架後端、雲端同步、AI、社群或付費服務。

### 1.1 預設決策

| 項目 | 決策 | 備註 |
|---|---|---|
| 平台 | Android 原生 | Kotlin |
| UI | Jetpack Compose + Material 3 | 使用穩定版依賴 |
| 架構 | 單一 App 模組起步，MVVM + Repository | 避免過度拆分 |
| 非同步 | Kotlin Coroutines + Flow | 不在主執行緒做網路或資料庫操作 |
| HTTP | OkHttp | 有逾時、重導向與回應大小限制 |
| RSS | 安全 XML Pull Parser | 不接受外部實體／DTD；容錯常見 RSS 擴充欄位 |
| 音訊 | AndroidX Media3 ExoPlayer + MediaSessionService | 系統媒體控制、背景播放 |
| 離線 | Media3 DownloadService + DownloadManager | 與串流播放器共用快取／下載索引時須按官方模式配置 |
| DB | Room（SQLite） | Schema migration 必須測試 |
| 圖片 | Coil for Compose | 快取封面 |
| 定期同步 | 第二階段 WorkManager | MVP 僅前景手動更新及開啟時有限度更新 |
| 最低 Android | API 26（Android 8）暫定 | 正式實作前檢查依賴相容性 |
| 發布 | 可側載 APK | Play 商店上架不在 MVP 範圍 |

**版本政策：** 不在本基準版鎖定套件版本號。Coding Agent 開工時查證官方最新穩定相容組合，將版本鎖定於 Gradle Version Catalog 並記錄來源與日期；不得直接使用 alpha、beta、RC 版本。

## 2. 使用者故事與 MVP 範圍

### 2.1 必須實作（P0）

- US-01：輸入 HTTPS/HTTP RSS URL，解析並訂閱節目；重複訂閱不新增重複資料。
- US-02：訂閱列表顯示節目名稱、封面與最新集數；可取消訂閱。
- US-03：節目頁列出集數，含標題、日期、時長（若 RSS 有提供）、播放狀態。
- US-04：手動更新訂閱，保留既有播放進度；更新失敗不刪除既有資料。
- US-05：播放、暫停、跳轉、前進 30 秒、後退 15 秒、0.75x～2.0x 調速。
- US-06：鎖屏及切換 App 後可繼續播放，支援通知列、藍牙耳機及媒體按鍵。
- US-07：保存每集播放位置與完成狀態；重新開啟可續播。
- US-08：單集下載、取消、刪除下載；已下載集數在飛航模式可播放。
- US-09：顯示明確錯誤及重試操作，不因網路失敗或不合法 RSS 而閃退。
- US-10：提供下載容量與刪除操作，避免無限占用儲存空間。

### 2.2 延後（P1）

節目名稱／關鍵字全網搜尋（需評估 Podcast 目錄 API）、睡眠計時、播放佇列、定期 RSS 同步、集數篩選、訂閱排序。（OPML 匯入匯出已於 2026-12-27 第一批修正提前實作，見文末修訂紀錄。）

### 2.3 不在範圍（P2）

使用者登入、跨裝置同步、自架 Podcast 目錄、AI 生成、廣告投放、訂閱付費、節目上傳／代管、社群互動。

## 3. 系統架構

```text
Compose UI / Navigation
        ↓
ViewModel (StateFlow, UI events)
        ↓
Repositories ────────────────→ Room DB
  ├─ SubscriptionRepository
  ├─ FeedRepository ─────────→ HTTP → RSS XML
  ├─ PlaybackRepository ─────→ MediaController → MediaSessionService → ExoPlayer
  └─ DownloadRepository ─────→ Media3 DownloadService / DownloadManager
```

### 3.1 核心原則

1. App 不代理 Podcast 音訊：播放與下載直接請求發布者的音訊 URL。
2. MediaSessionService 為唯一播放狀態權威來源；UI 透過 MediaController 觀察狀態，避免雙播放器。
3. Room 保存訂閱、集數、進度與下載關聯；Media3 下載索引保存下載引擎狀態，兩者以穩定 episodeId 對應。
4. 所有網路作業有取消、逾時、重試上限；不得無限制輪詢。
5. 更新 RSS 採 upsert，不覆寫使用者的播放進度與完成狀態。

## 4. 資料模型（邏輯 Schema）

### Podcast
- `id: String`：內部穩定 ID（由正規化 Feed URL 雜湊產生；若 URL 改變需有遷移策略）。
- `feedUrl: String`：唯一索引。
- `title: String`, `author: String?`, `description: String?`, `imageUrl: String?`。
- `lastFetchedAt: Long?`, `lastFetchStatus: String?`, `subscribedAt: Long`。

### Episode
- `id: String`：內部穩定 ID（Podcast ID + RSS GUID；缺 GUID 時使用可重現的替代鍵）。
- `podcastId: String`：外鍵。
- `guid: String?`, `title: String`, `description: String?`。
- `audioUrl: String`, `publishedAt: Long?`, `durationMs: Long?`, `imageUrl: String?`。
- `playbackPositionMs: Long`（預設 0）、`completed: Boolean`（預設 false）。
- `lastPlayedAt: Long?`。

### DownloadRecord
- `episodeId: String`：唯一鍵，對應 Media3 download request ID。
- `requestedAt: Long`, `lastKnownState: String`。
- 實際進度、檔案狀態以 Media3 下載索引為準，避免雙來源不一致。

### Settings
- `key: String`, `value: String`（或採 DataStore Preferences）。
- 播放速度、預設跳轉秒數、行動網路下載政策等使用 DataStore；不儲存帳密。

**重要資料風險：** RSS GUID 不一定唯一或穩定；必須定義缺值、重複與 Feed URL 轉址的處理，並在測試中覆蓋。不得單靠標題當唯一鍵。

## 5. 主要流程

### 5.1 訂閱
1. 驗證 URL scheme 僅允許 HTTP/HTTPS；阻擋 `file:`、`content:` 等本機資源。
2. HTTP GET，設定合理逾時、最大下載大小、有限重導向次數。
3. 解析 RSS channel 與 item，辨識 enclosure 音訊；拒絕沒有有效節目資訊的來源。
4. Transaction 寫入 Podcast 與 Episode；成功後更新畫面。
5. 失敗時保留既有資料，顯示原因與重試按鈕。

### 5.2 播放
1. 選擇 Episode → 取得已下載狀態及音訊 URL。
2. 有完整下載則走本機下載快取；否則串流。
3. 以 MediaController 控制 MediaSessionService，播放狀態不由 Compose 畫面自行維護。
4. 定期（例如 10～15 秒）及暫停／切換集數／服務停止時保存進度。
5. 播放結束標記完成；續播時對接近尾端的進度提供合理處理。

### 5.3 下載
1. 下載前檢查音訊 URL 與可用儲存空間；下載由 Media3 服務管理。
2. 顯示排隊、下載中、完成、失敗；提供取消與重試。
3. 不假設所有伺服器都支援 HTTP Range 或可續傳。
4. 刪除下載須同步清理 Media3 索引／快取與畫面狀態。
5. 對需要登入、DRM 或無法合法取得的音訊不嘗試繞過保護。

## 6. 畫面與導航

| 畫面 | 功能 |
|---|---|
| LibraryScreen | 訂閱節目列表、更新、加入 RSS |
| AddFeedScreen | 輸入 URL、驗證與錯誤回饋 |
| PodcastDetailScreen | 節目介紹、集數列表、取消訂閱 |
| PlayerScreen | 封面、播放控制、進度條、速度設定 |
| DownloadsScreen | 已下載／下載中、取消與刪除 |
| SettingsScreen | 下載政策、儲存空間、App 版本 |

持續顯示迷你播放器，點擊進入 PlayerScreen。離開畫面不停止播放。

## 7. Android 平台與安全規格

- 正確宣告 `INTERNET`、媒體前景服務相關權限與 Service 類型；依實際 targetSdk 適配通知權限與背景執行限制。
- 僅在播放／下載所需時使用前景服務；不可任意常駐。
- RSS XML 禁止 DTD／外部實體，限制大小、節點深度、文字長度，防止 XML 炸彈與記憶體耗盡。
- 對 RSS 的 HTML 描述內容採安全顯示，不在 WebView 任意執行腳本。
- 封面、音訊及 RSS 來源皆為不受信任輸入，應驗證 scheme 與避免危險重新導向。
- 如支援 HTTP Feed，需明確定義 Android cleartext policy；預設優先 HTTPS，不為了方便全面放寬所有明文流量。
- 禁止記錄敏感 URL query token 或使用者私密 Feed URL 到正式版 log。
- 不申請非必要儲存權限；使用 App 專屬儲存空間。
- 不內建分析 SDK、廣告 SDK 或使用者追蹤。

## 8. 專案目錄基準

```text
android-podcast/
├─ README.md
├─ docs/
│  ├─ SDD.md
│  ├─ ADR/                   # 架構決策紀錄
│  ├─ TEST_PLAN.md
│  └─ RELEASE_CHECKLIST.md
├─ app/
│  └─ src/
│     ├─ main/java/.../
│     │  ├─ ui/              # Compose screens/components
│     │  ├─ viewmodel/       # UI state and actions
│     │  ├─ data/local/      # Room DAO/entities
│     │  ├─ data/remote/     # HTTP/RSS
│     │  ├─ data/repository/ # Repository interfaces/implementations
│     │  ├─ playback/        # MediaSessionService / Controller
│     │  ├─ download/        # Media3 download integration
│     │  └─ di/              # Lightweight dependency wiring
│     └─ test/               # Unit tests
├─ gradle/libs.versions.toml
└─ .github/workflows/        # 可選 CI
```

## 9. 開發階段、交付與驗收

### Phase 0 — 環境及可行性驗證
- 查證 Android 官方文件、依賴版本與授權。
- 建立可編譯的 Android 專案；完成真機或模擬器部署。
- 建立一個可測試的 RSS fixture 與一段測試音訊。
- **Gate**：`assembleDebug` 成功、App 可啟動、測試資源可讀取。

### Phase 1 — RSS + 本機資料
- 實作訂閱、取消訂閱、更新、Room schema、資料遷移測試。
- **Gate**：三個不同 RSS 能正確解析；重複訂閱不重複；離線時既有清單仍可見；無效 XML 不閃退。

### Phase 2 — 播放與背景控制
- 實作 MediaSessionService、播放 UI、進度保存、耳機及鎖屏控制。
- **Gate**：切換 App、鎖屏後可播放；重新開啟可續播；系統媒體控制可操作。

### Phase 3 — 離線下載
- 實作下載狀態、離線播放、取消、重試、刪除與容量管理。
- **Gate**：完整下載後在飛航模式播放；下載中斷可回報；刪除後空間釋放。

### Phase 4 — 品質與發行
- 完成單元測試、整合測試、真機測試、權限稽核、Release build。
- **Gate**：無阻斷性缺陷；產出可安裝 APK、README、測試報告與已知限制。

## 10. 測試案例基線

| ID | 情境 | 預期結果 |
|---|---|---|
| T01 | 有效 RSS | 訂閱成功，集數正確 |
| T02 | 重複訂閱 | 不產生重複 Podcast |
| T03 | 無效 XML / 超大 Feed | 可控失敗，不閃退 |
| T04 | 網路斷線時更新 | 舊資料保留，可重試 |
| T05 | GUID 缺失或重複 | Episode ID 決策可重現且無不當覆蓋 |
| T06 | 鎖屏及切 App | 音訊不中斷 |
| T07 | 藍牙耳機媒體按鍵 | 播放／暫停正確 |
| T08 | 重啟 App | 播放進度可恢復 |
| T09 | 飛航模式播放已下載集數 | 正常播放 |
| T10 | 下載中網路中斷 | 狀態可追蹤，不損毀資料 |
| T11 | 刪除已下載集數 | 索引與檔案正確清理 |
| T12 | DB schema 升級 | 訂閱及進度保留 |
| T13 | 音訊 URL 403/404 | 顯示錯誤與重試，不閃退 |
| T14 | 旋轉螢幕／切換頁面 | 播放器不重建、不停止 |

## 11. Coding Agent 自主執行規範

### 11.1 可自行決策

- 官方穩定套件版本、內部類別命名、畫面元件拆分、測試框架、錯誤訊息文案。
- 一般技術障礙可使用子代理並行研究，但主代理必須整合結論、記錄 ADR，不得讓多代理同時改寫相同檔案。
- 遇到相容性問題可選擇同等開源方案，需留下理由與驗證證據。
- 測試失敗可修復與重試；相同錯誤連續三次或同階段超出合理重試上限時，改用替代方案並記錄。

### 11.2 人工確認邊界（RevC）

只有以下四種情況需暫停相關操作並詢問人工：
1. 不可逆刪除或覆寫既有真實使用者資料。
2. 重大資安或隱私風險。
3. 產生額外費用、付費 API、訂閱或付費基礎設施。
4. 無法自行合理判斷、將重大影響產品方向的架構決策。

其他情況由 Agent 採用最簡單可行方案繼續開發。正常 App 內由使用者確認的刪除、測試 fixture 清理、非破壞性重構與常規測試均無須人工批准。對外發布及使用真實憑證不可擅自進行；如需使用且觸及上述風險，才提請確認。

### 11.3 工作回報格式

每一階段需提供：`完成項目`、`修改檔案`、`建置與測試指令`、`測試結果`、`未解決問題`、`ADR 編號`、`下一階段工作`。不得將未執行的測試標為 PASS。若缺少 Android SDK／模擬器／真機，須標示 `BLOCKED` 或 `NOT RUN`，不得假設已驗證。

## 12. 風險、限制與後續議題

| 風險 | 處理方式 |
|---|---|
| RSS 格式不一致 | 建立多種真實／模擬 Feed fixture 與容錯測試 |
| 音訊伺服器禁止下載或不支援 Range | 顯示限制；不繞過驗證及 DRM |
| Android 背景執行限制 | 使用官方 MediaSessionService / DownloadService，真機驗證 |
| 大量集數造成 DB 或 UI 效能問題 | 分批處理、適當索引、LazyColumn |
| 網址轉址、GUID 改變造成重複 | 正規化與遷移策略，記錄例外 |
| 長期離線造成資料過期 | 明確標示最後更新時間 |
| Podcast 搜尋服務成本／授權 | 第二階段再評估，不阻擋 MVP |

## 13. 完成定義（Definition of Done）

- P0 使用者故事全數完成，對應測試有明確結果。
- Debug／Release 建置成功，交付可安裝 APK。
- 在可用的 Android 真機上完成鎖屏、耳機、背景播放與飛航模式測試；如未具備真機，須明確列為待驗證，不可宣稱完成。
- 無硬編碼 API Key／帳密，無未說明的付費依賴。
- README 包含環境需求、建置方式、安裝方式與故障排除。
- 保留 SDD、ADR、測試報告與已知限制。

## 14. 開發代理啟動指令（可直接複製）

> 請以 `docs/SDD.md` 作為唯一產品規格基準，採規格驅動開發完成 Android Podcast MVP。先執行 Phase 0，驗證 Android SDK、Gradle、依賴與官方 Media3 API 相容性，再依 Phase 1～4 實作。一般技術問題請自行查閱官方文件、必要時啟用子代理研究，主代理負責整合與記錄 ADR；不要為一般技術細節反覆詢問。不得引入付費 API、後端、帳號系統或雲端同步。每個 Phase 必須建置與測試，保留可重現指令、測試輸出與未解決問題。無法執行的測試標示 NOT RUN，不得宣稱 PASS。只有觸及 SDD 第 11.2 節的重要人工決策事項時才停下來詢問。禁止擅自推送、合併或覆寫既有 Repo。

---

**基準註記：** 本文件為設計基線，不表示已建立 Android 專案或已通過任何建置／測試。正式開發前需依官方文件確認最新穩定依賴及 Android 平台限制。

## 15. v1.0 基準補充與衝突解決（優先於前文）

### 15.1 版本及決策優先順序

衝突時優先順序：本節明確補充 > SDD 其餘章節 > ARCHITECTURE.md > DATABASE.md > TEST_PLAN.md > DECISIONS.md。實作發現不可行時記錄 ADR，僅可在不改變 P0 行為與成本／隱私約束下自行修訂；重大變更必須取得人工同意。版本選擇需於 Phase 0 以 Android 官方及 Maven 發布資訊驗證，不能依賴本文件所列版本為最新。

### 15.2 重要行為約定

- 訂閱網址支援 HTTP 與 HTTPS；HTTPS 優先。對 HTTP 不全面開啟明文流量權限，必須實作最小範圍的 Android 網路安全設定，若平台限制無法滿足則顯示明確錯誤並記錄 ADR。
- 取消訂閱：需顯示確認；預設刪除該節目與集數中繼資料及播放紀錄，並清理關聯下載；這是 App 內由使用者明確觸發的正常功能，不等同代理可擅自刪除其他檔案。
- 下載檔案只存 App 專屬儲存區；解除安裝會移除本機資料與下載。
- Podcast ID 使用本機產生 UUID；feedUrlCanonical 設唯一索引，避免 URL 改變造成主鍵連鎖變更。Episode ID 使用本機 UUID，另設 feed-scoped identityKey 唯一鍵，並保留 GUID 與 enclosure URL 用於比對。
- 同一 RSS GUID 重複或不可信時，先以有效 GUID + podcastId 比對；若同一 Feed 中 GUID 衝突，使用 enclosure URL 加發布日期形成替代鍵，不能以標題單獨去重。遇到來源修改 GUID，採保守新增並記錄，禁止錯誤合併進度。
- 只播放有有效 enclosure URL 的集數；不支援需登入、DRM 或特殊授權的音訊。
- 播放完成以播放器自然抵達結尾為準；接近尾端續播時顯示可重播行為，避免自動跳到尾端。
- 儲存進度採 10 秒週期、暫停、切換與服務結束時寫入；允許意外斷電損失不超過最近一次保存間隔（盡力而為）。
- RSS 手動更新可隨時執行；開啟 App 時僅對距上次成功同步超過 30 分鐘的訂閱觸發一次更新，不啟用背景排程。
- 下載預設僅非計量網路（通常為 Wi-Fi），由 Media3 DownloadManager requirements 持續執行；使用者可在設定中允許計量網路下載。
- 不自動刪除未播放集數；使用者可刪除單集下載。

### 15.3 最低品質門檻

- Release APK 必須可建置並簽署；無正式發布金鑰時交付可安裝的 debug APK，Release 簽署列為待人工提供金鑰，不得產生並冒稱正式發布金鑰。
- 依賴授權與第三方商標／封面使用風險須記錄；不轉載音訊、不建立公開節目目錄鏡像。
- UI 必須至少支援繁體中文，其他語言延後。
- 自動化測試至少覆蓋 RSS、ID/去重、資料庫遷移、進度邏輯、下載狀態映射；實機媒體鍵與背景限制必須另列人工驗證結果。

## 16. 文件交付與變更管理

變更先實作、測試、附上實際輸出，再更新 DECISIONS.md 與本文件修訂紀錄。禁止以沒有測試證據的推測代替 PASS。v1.0 的 P0 範圍凍結；後續變更建立 v1.1 修訂紀錄。


## 追加需求 US-10：Apple Podcasts 分享網址訂閱（v1.0 修訂 A）
- 訂閱輸入框同時接受一般 RSS URL 與 Apple Podcasts 節目分享網址；自動辨識、解析 RSS，沿用原訂閱交易流程。不得把 Apple HTML 網頁當作 RSS。
- 支援 `podcasts.apple.com/{country}/podcast/{slug}/id{numericId}`、無 slug 的合法節目路徑、可有 `?i={episodeId}` 等查詢參數。`i` 為單集 ID，不可當節目 ID。辨識時依受信任 host 與路徑的 `id{numericId}` 取得節目 ID，不能從任意字串抓數字。其他網域（含偽裝子網域）不得進入 Apple 解析器。
- 使用 Apple 公開 iTunes Lookup API：`https://itunes.apple.com/lookup?id={id}&entity=podcast`；僅接受 `collectionType=Podcast`（大小寫及實際回傳格式以官方文件/fixture 驗證）、匹配 collectionId、非空且合法的 `feedUrl`。不得要求 Apple ID、登入、私有 API 或爬取 Apple 網頁。
- 查詢成功後對 feedUrl 執行原 RSS 驗證、下載、解析、訂閱交易；只有完整成功才新增訂閱。Apple Lookup 查無、未提供 feedUrl、地區限制、HTTP 429/5xx、逾時、JSON 錯誤、RSS 不可讀等，應顯示可理解的分類錯誤、允許重試與手動輸入 RSS URL；不得猜測 Feed 網址。
- Apple Lookup 可能受服務政策、資料完整性或地區差異影響，並非所有 Apple Podcasts 連結均能轉成公開 RSS。`podcasts.apple.com` 單集連結只訂閱所屬節目；不保證定位到單集。
- 對 HTTP/HTTPS 僅允許受信任的 Apple 節目 host；遵循既有 URL 安全政策（阻擋內網/loopback/link-local/非 HTTP(S) 目的地、限制重導向與大小、逾時），Lookup JSON 另設上限與 schema 驗證；不記錄含敏感參數的完整 URL。
- 訂閱去重以 RSS canonical feed URL 為第一層；再以安全且已驗證的 feed 重導向別名及 Apple collectionId 映射協助識別。若 ID 對應不同 RSS 或不同 Apple ID 指向同一 Feed，不得靜默覆寫現有訂閱/播放進度；維持既有 podcast UUID，僅在驗證相同來源後新增別名。所有寫入須具交易性。
- 先不支援 Apple 短連結、Universal Link 重導頁、Apple 私有或需授權節目；不可將 Apple Lookup 當成完整搜尋 API。若官方回應欄位/政策變動，Agent 須更新 ADR 與測試 fixture。
- 驗收：貼入有效 Apple 節目分享網址，無需手動找 RSS 即可訂閱；同一節目以 Apple URL、RSS URL 重複加入不產生第二筆；解析失敗不破壞既有資料。

## RevB 開發基準補充（2026-10-23）
此節優先於本文舊版相牴觸敘述；完整細節以 `ARCHITECTURE.md`、`DATABASE.md`、`TEST_PLAN.md`、`DECISIONS.md` 為準。
1. 首個正式版本的 Room Schema v1 已包含 Apple/RSS 來源別名。後續 Schema 變更須提供非破壞性 Migration 與測試。
2. MVP 只保證 HTTPS RSS；HTTP 來源先嘗試 HTTPS 升級，失敗須提示使用者，禁止全域允許明文流量。
3. Apple Podcasts URL 以合法節目 ID 查 iTunes Lookup，驗證 feedUrl 並解析 RSS 才訂閱；`?i=` 不作節目 ID，Apple ID 僅作來源別名。
4. MediaSessionService 唯一持有 ExoPlayer，UI 經 MediaController；下載與串流共用 Media3 CacheDataSource/SimpleCache，DownloadIndex 為下載狀態權威。
5. RSS 需防 XXE/惡意重導向/過大內容，支援 ETag/Last-Modified/304 與保守去重；更新失敗不刪除既有資料。
6. G0～G4 為強制驗收關卡；未驗證的項目不可標示 PASS。Podcast 目錄搜尋及需金鑰服務不屬 MVP。

## RevC 個人自用 MVP 規格優先原則（2026-10-23）

- 本專案僅供個人自用，MVP 優先；不導入企業級流程、複雜分層、額外後端、登入、雲端同步或非必要自動化基礎設施。
- 技術決策及一般故障由 Coding Agent 自主處理；只有第 11.2 節四類重大例外才詢問人工。
- G0～G4 只作為品質驗證，不作為人工簽核或等待點；不能驗證的項目需明確記錄，不得偽稱通過。
- 保留 RSS、Apple Podcasts 網址轉 RSS、播放、續播、背景播放與離線下載等 P0 核心需求，不以「簡化」為由刪減。
- 若 RevA/RevB 的人工介入規則與本節牴觸，以 RevC 及 `AGENTS.md` 的現行規則為準。

## 修訂紀錄：2026-12-27 圓桌第一批修正（個人自用）

- 304 不再被當重導向；http 輸入失敗保留真正錯誤原因，不再改寫成 HTTP_NOT_SUPPORTED。
- 安全瘦身：移除預先 DNS 解析、雲端 metadata 特例與過寬 IP 範圍封鎖；保留字面私有
  IP／loopback／localhost 檢查、HTTPS 預設、擋 userinfo 與資源上限。DTD 掃描涵蓋全文
  與 UTF-16，解析器安全設定失敗不再吞掉，跳過元素仍檢查深度。
- 訂閱去重查詢含 FEED_URL alias 與重導向 final URL；重複 GUID 的集數一律用 fallback
  key，順序反轉不掛錯進度，舊資料列以 GUID＋音訊網址＋日期對齊。
- 孤兒下載對帳先確認集數存在；下載索引讀取失敗不當空清單、不誤刪紀錄。
- 播放進度寫入序列化、切集不歸零、服務結束等待最後一筆；預設速度於播放開始套用。
- OPML 最小匯出／匯入（只搬訂閱網址）；POST_NOTIFICATIONS 宣告與非阻斷請求；
  略過集數與 0 集提示回饋 UI；enclosure 挑第一個有效音訊候選。
- 當時未做（第二批或待決）：相對網址補全、http enclosure 安全升級、文件整併、簽章金鑰、
  純 HTTP 例外、私有 IP 檢查去留。

## 2027-01-02 訂閱來源驗證

已知 Apple ID 的 Lookup 回傳新 RSS 網址時，輸入網址或重導向終點須能以
canonical URL 或 Feed 別名對應原節目。若兩者皆未知或指向其他節目，
回報 `FEED_CONFLICT`，保留原節目、集數、播放進度與別名。寫入前在同一筆
Room 交易內重新核對來源，避免並行訂閱造成誤合併。

## 個人簽署版發布

沿用 fix/roundtable-batch1 的手動更新功能。GitHub Actions 在 main 推送或手動執行時，
先檢查四個簽章 Secrets，再執行單元測試、建置簽署 APK，最後發布
PodFlow-v1.0.<run_number>.apk。標籤尾碼須等於 versionCode。缺少簽章資料或測試失敗時停止發布。
金鑰與密碼只存於本機及 GitHub Secrets，備份須可用同一別名讀取。

## 修訂紀錄：2027-01-02 文件整理

- 文件去衝突：刪除舊草稿（_SOURCE_DRAFT_v0.1）、Phase 任務表（TASKS）、
  技術審查表（TECH_REVIEW）與版本基準檔（VERSION），內容由 Git 歷史保存；
  現行文件以 SDD（規格）、AGENTS（工作規則）、DECISIONS（ADR）、
  TEST_PLAN/TEST_REPORT（測試）、PENDING_DECISIONS（未決）、
  RELEASE_CHECKLIST（簽章與發布）為準。
- 狀態同步：固定簽章、Actions 自動發布、App 內檢查更新、實機冒煙通過。
