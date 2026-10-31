# ARCHITECTURE — Android Podcast v1.0

## 架構與責任

- 單一 `:app` Gradle 模組；Kotlin、Compose Material3、MVVM、Repository、Coroutines/Flow。避免先行建立多模組及 DI 框架。
- `ui/`：Compose 畫面及導航；不得直接使用 DAO 或 ExoPlayer。
- `viewmodel/`：UiState/事件，持有 Repository；取消畫面時取消不必要網路請求。
- `data/remote/`：OkHttp、FeedFetcher、XML Pull Parser；只回傳已驗證的 domain model。
- `data/local/`：Room entities、DAO、Migration；DataStore 保存設定。
- `data/repository/`：交易性更新、去重、錯誤映射；不覆寫本機播放狀態。
- `playback/`：唯一 ExoPlayer 實例位於 MediaSessionService；UI 透過 MediaController 連線。
- `download/`：Media3 DownloadService、DownloadManager、DownloadIndex、共用 Cache 配置；由官方相容版本 API 實作。
- `di/`：簡單 AppContainer/工廠，集中生命週期與注入；測試可替換。

## 事件與資料流

1. 新增訂閱：UI → ViewModel → FeedRepository.fetchAndParse → SubscriptionRepository.transaction → Room Flow → UI。
2. 播放：UI → PlaybackRepository → MediaController → MediaSessionService → ExoPlayer；服務發布 MediaSession 狀態，定期寫回 Room。
3. 下載：UI → DownloadRepository → DownloadService/DownloadManager → DownloadIndex；畫面由下載引擎狀態映射，不以 Room 的狀態字串作唯一真相。
4. 更新：按訂閱序列或有限併發（上限 3）抓取；個別失敗不影響其他訂閱。

## 安全與可靠性

- Feed URL 限 http/https，限制 redirect <= 5、Feed 大小 <= 20 MiB（RevC 實測調整，見 ADR-019）、connect/read timeout 各 15/30 秒；不允許 XML DTD/外部實體；文字欄位限長，防止巨型文件。
- 限制 RSS XML 解析節點深度（建議 <= 32）及單次 items 上限（建議 5000）；超限顯示錯誤而非閃退。
- 網址需防止非預期本機 scheme、file/content；若未來加 WebView 必須重新進行威脅評估。
- Android 網路安全：優先 HTTPS，MVP 僅保證 HTTPS Feed；對 HTTP 來源先嘗試 HTTPS 升級，失敗回報不支援並提供手動 HTTPS RSS 入口。不得為任意 HTTP 網域全域開放明文流量；如要變更此 P0 安全決策須人工核准。
- 訂閱操作對不可達的內網／loopback／link-local 位址需設置安全策略，避免未來擴充遠端服務時引入 SSRF；單機 App 的實際限制在 ADR 說明。
- HTTP 錯誤、無網路、無儲存空間、403/404、資料庫錯誤均映射成可讀訊息。

## Android 生命週期

- Service 擁有播放器，不跟隨畫面重建；在 `onDestroy` 正確釋放播放器與 session。
- 媒體通知、音訊焦點、耳機拔除、藍牙媒體鍵依 Media3 官方模式處理。
- `MediaSessionService` 和 `DownloadService` 的權限、foregroundServiceType、通知／Android 版本行為須在 Phase 0 驗證。
- 音訊下載使用 Media3 管理的持久化索引與快取；啟動時執行輕量對帳。

## 非功能性需求

- 無伺服器、無帳號、無追蹤 SDK、無 API Key。
- 100 個訂閱、每節目 1000 集的測試資料下，列表須可捲動且不造成明顯主執行緒阻塞；用 LazyColumn 與索引／分頁降低記憶體負擔。
- 無網路時可讀本機資料、播放完整下載音訊；更新失敗保留舊資料。
- 所有日期儲存 UTC epoch 毫秒，UI 依裝置時區顯示。


## Apple URL 解析擴充（v1.0 修訂 A）
`SubscribeViewModel → SubscriptionInputResolver → [RssUrl | ApplePodcastUrl] → ApplePodcastLookupClient → feedUrl → FeedRepository → Room transaction`。
- Resolver 純函式、可單元測試；LookupClient 用 OkHttp，與 RSS fetch 分離，便於 mock 回應。
- 對 Apple host 僅精確匹配 `podcasts.apple.com`（可正規化 host 大小寫），不要使用 `endsWith("apple.com")`。
- Apple Lookup 回應僅為定位 RSS 的線索；RSS 實際成功解析才構成訂閱成功。
- 網路 I/O 在 IO dispatcher，UI 顯示解析中/載入中/成功/失敗，支援取消；限制並行與重試次數，429 遵守 Retry-After（合理上限）。

## RevB 元件與安全契約
- 單一 `:app` 模組，MVVM + Repository + Coroutines/Flow；MediaSessionService 唯一持有 ExoPlayer/MediaSession，Compose UI 僅透過 MediaController 操作。
- Media3 DownloadService/DownloadManager/DownloadIndex 與播放器使用同一個持久化 SimpleCache、CacheDataSource.Factory 與相容 cache key。離線已下載音訊不得再向網路請求；URL 變更時先確認既有快取可用，不得靜默丟失下載。
- AndroidManifest 需含 FOREGROUND_SERVICE、FOREGROUND_SERVICE_MEDIA_PLAYBACK 與 MediaSessionService `foregroundServiceType=mediaPlayback`；DownloadService 的前景服務宣告依 Phase 0 鎖定的 Media3 版本核對官方範例。
- Apple URL 僅接受 `https://podcasts.apple.com/` 合法節目路徑 `id{digits}`；`?i=` 為單集參數不得代替節目 ID。Lookup 僅為取得 RSS 線索，必須檢查 ID、內容型態與 feedUrl，且 Feed 驗證成功才寫入訂閱。
- 對使用者提供的 URL 與每次重導向重新檢查 scheme、userinfo、host、DNS/IP；拒絕 loopback、link-local、私有位址及非 HTTP(S)；禁止 DTD/XXE，限制回應解壓後大小、XML 深度、item 數及文字長度。URL query 可能包含 token，不得寫入明文日誌。
- Apple Lookup 與 RSS 網路請求設定 timeout、response size、redirect hops 與有限重試；429 尊重 Retry-After。網路失敗時提供可理解錯誤與手動 RSS 後備。
- RSS 更新支援 ETag/Last-Modified/304；音訊焦點、耳機拔除、媒體鍵、Service 重建與系統終止限制納入實機驗證。
