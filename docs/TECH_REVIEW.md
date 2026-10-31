# Podcast App SDD v1.0 RevA — 技術研究與架構審查
日期：2026-10-23
狀態：有條件通過；文件審查，不代表程式已驗證。

## 審查基準
來源：PodcastApp_SDD_v1.0_RevA.zip（SDD、ARCHITECTURE、DATABASE、TEST_PLAN、TASKS、AGENTS、DECISIONS）。
官方參考：
- https://developer.android.com/media/media3/session/background-playback
- https://developer.android.com/media/implement/playback-app
- https://developer.apple.com/library/archive/documentation/AudioVideo/Conceptual/iTuneSearchAPI/LookupExamples.html
- https://developer.apple.com/library/archive/documentation/AudioVideo/Conceptual/iTuneSearchAPI/index.html
- https://github.com/Podcastindex-org/docs-api

## P0：開發前應修正
1. **資料庫基準衝突**：目前原始 schema v1 + Apple 擴充 v2，但尚未發版。正式新專案直接建立包含 podcast_source_aliases 的 schema v1；若已存在測試 DB，僅於開發環境重建。發布後必須 Migration，不可破壞使用者資料。
2. **下載與播放資料來源**：確保 ExoPlayer 使用能讀取 DownloadManager 同一 SimpleCache/DownloadIndex 的 CacheDataSource.Factory；完整下載優先本機，離線時不可依賴網路；禁止建立兩套互不相通的 cache。下載 ID 固定以 episode UUID 為主，需處理 URL 變更的策略。
3. **前景服務權限**：Manifest 應宣告 FOREGROUND_SERVICE、FOREGROUND_SERVICE_MEDIA_PLAYBACK 與 service foregroundServiceType=mediaPlayback；針對 target SDK 實測通知、背景啟動與媒體控制。DownloadService 的服務型別與權限依實際 Media3 版本官方文件驗證。
4. **HTTP 相容性**：既有規格同時要求支援任意 HTTP Feed 又禁止全域 cleartext。Android network security config 無法動態為任意網域新增例外。建議 MVP 僅保證 HTTPS；HTTP URL 先嘗試安全升級至 HTTPS，失敗則提示不支援／需手動 HTTPS URL。若 HTTP 是不可刪減的 P0，屬需人工核准的安全取捨。
5. **URL 與 redirect 安全**：Apple host 精確比對 podcasts.apple.com；每一跳重新驗證 scheme/host/解析後位址；禁止 userinfo、file/content、loopback、link-local 等非預期目的地。對公網 IPv4/IPv6 與 DNS rebind 做保守處理；勿聲稱客戶端 SSRF 防護等同伺服器邊界。URL query 可能有 token，不可直接記錄。
6. **Podcast 身分**：Apple collectionId 是別名，不是本機主鍵；先以已驗證 canonical feed 匹配，再以 alias 輔助；不確定時禁止自動合併。RSS GUID 在單 Feed 內可能重複，使用保守 fallback，不能覆寫既有播放進度。

## P1：第一版應補強
7. **RSS 解析**：支援 RSS 2.0 + 常見 iTunes tags；保留 XML namespace；禁用 DTD/外部實體；限制解壓後大小、items 數、文字長度與解析深度；對缺 enclosure 的集數略過或顯示不可播放。應支援 ETag/Last-Modified/304 與更新失敗保留舊資料。
8. **Apple Lookup**：輸入路徑限定合法節目路徑中的 id{digits}；`?i=` 不當作節目 ID；Lookup JSON 設上限、timeout、429 Retry-After、有界重試；嚴格驗證回傳 collectionId、feedUrl 與 podcast 類型；不得假設所有 Apple 節目都有公開 RSS。查詢結果需以實際 API fixture 驗證，避免對 collectionType 大小寫做未經測試的硬性判斷。
9. **背景播放狀態**：MediaSessionService 唯一持有 Player；UI 用 MediaController；音訊焦點、becoming noisy、耳機媒體鍵、服務重建、進度保存與完成狀態均需真機測試。不可承諾強制停止／被系統終止後仍無條件繼續播放。
10. **下載策略**：預設 Wi-Fi、可允許計量網路；不足空間、斷點續傳、檔案完整性、失敗重試、取消訂閱後索引與 cache 對帳。Media3 DownloadIndex 為下載狀態權威；Room 僅儲存關聯。
11. **訂閱入口 UX**：單一欄位接受 RSS 與 Apple Podcasts URL；分類顯示失敗原因；提供手動 RSS 後備；剪貼簿貼入不得自動發送至第三方，需使用者按確認。
12. **搜尋功能範圍**：原 MVP 僅支援貼網址，無節目目錄搜尋。若產品名稱與 UX 宣稱『搜尋 Podcast』，需標示第二階段。Podcast Index 需要 API 金鑰，不能直接硬編碼在可逆向的 APK；若未建後端，先評估其他公開目錄與授權條件，不納入 P0。

## 技術架構定案
- Kotlin、Jetpack Compose、單一 :app 模組、MVVM、Repository、Coroutines/Flow。
- Room (含 aliases 的正式 schema v1)、DataStore、OkHttp、XML Pull Parser。
- Media3 ExoPlayer + MediaSessionService + MediaController；Media3 DownloadService/DownloadManager/DownloadIndex；共用 cache 及 DataSource。
- 不需帳號、不建後端、不含追蹤 SDK、不硬編碼 API Key。
- 最低 Android API 26；實際 compileSdk、targetSdk、AGP、Gradle、Kotlin、Media3、Room 版本由 Phase 0 以官方相容矩陣鎖定，產生版本表與 dependency lock/verification。

## 驗收關卡
- G0：官方依賴相容、可編譯最小專案、Manifest 權限檢查。
- G1：RSS/Apple URL fixture 單元測試、Apple Lookup 模擬測試、資料庫去重與交易測試。
- G2：單一 Player + MediaSessionService，實機鎖屏、媒體鍵、音訊焦點、旋轉及重啟。
- G3：下載後飛航模式播放、下載失敗恢復、解除訂閱清理、下載與播放共用 cache。
- G4：Debug APK 建置、Release 可建置性、測試報告、授權檢查與未驗證項目。

## 自主代理規則
技術細節可自行研究並記錄 ADR；子代理最多兩個並行、不得同時修改相同檔案；每階段留下可重現指令與測試輸出；不可將 NOT RUN 標記 PASS。付費、帳號、重大隱私與安全取捨、降低 P0 功能、破壞性資料操作需人工核准。

## 審查限制
本次為規格靜態審查與官方文件研究；未執行 Apple API 真實呼叫、Android 建置、模擬器或實機測試。上述 G0-G4 尚未 PASS。
