# DECISIONS — 決策與待驗證事項

| ID | 狀態 | 決策 | 理由／驗證 |
|---|---|---|---|
| ADR-001 | ACCEPTED | Kotlin + Compose + Media3 + Room | Android-only、降低背景媒體整合複雜度 |
| ADR-002 | ACCEPTED | Local-first、無後端及帳號 | 固定費用與部署複雜度最低 |
| ADR-003 | ACCEPTED | MVP 僅輸入 RSS URL，不做全網搜尋 | 避免 API 金鑰、額外授權及服務依賴 |
| ADR-004 | ACCEPTED | MediaSessionService 唯一播放器 | 避免畫面切換建立雙播放器 |
| ADR-005 | TO VERIFY | HTTP Feed 的最小 cleartext policy | 需以實際 Android SDK/Manifest 驗證 |
| ADR-006 | TO VERIFY | Media3 下載與播放共用 cache/index 配置 | 需依鎖定的 Media3 版本實作及測試 |
| ADR-007 | ACCEPTED | UUID 主鍵 + feed-scoped identityKey | 避免 Feed URL 變更導致關聯主鍵變更 |

新 ADR 以流水號追加，至少包含：問題、選項、決定、理由、風險、驗證結果、日期。不得把待驗證項目寫成已通過。


| ADR-008 | ACCEPTED | Apple Podcasts 節目 URL 以公開 iTunes Lookup API 轉為 RSS，再走既有訂閱流程 | 不需後端、帳號或網頁爬蟲；失敗提供手動 RSS |
| ADR-009 | ACCEPTED (RevB) | 尚未發版，來源別名表直接納入正式 Room schema v1 | 避免虛構 Migration，跨 Apple/RSS 入口去重 |
| ADR-010 | TO VERIFY | Apple Lookup 回傳欄位、地區覆蓋與 API 使用條款 | Phase 1 使用官方文件及實際 fixture 驗證，不宣稱所有連結可解析 |

## RevB 決策補充
| ID | 狀態 | 決策 | 原因 |
|---|---|---|---|
| ADR-011 | ACCEPTED | MVP 僅保證 HTTPS Feed；HTTP 先升級，失敗提示 | 避免任意 cleartext 全域開放 |
| ADR-012 | ACCEPTED | MediaSessionService 唯一持有 Player，UI 使用 MediaController | 播放狀態與生命週期一致 |
| ADR-013 | ACCEPTED | 播放與下載共用 Media3 SimpleCache/CacheDataSource，DownloadIndex 為權威 | 保證離線一致性 |
| ADR-014 | ACCEPTED | Apple collectionId 作 alias，不作主鍵；保守去重 | 防止誤合併與進度遺失 |
| ADR-015 | ACCEPTED | MVP 不含目錄搜尋、不內嵌第三方 API Key | 降低維護與安全成本 |
| ADR-016 | TO VERIFY | 依 Phase 0 官方相容矩陣鎖定版本、前景服務設定 | 避免在文件內猜測版本相容性 |

## RevC 決策（2026-10-23）

| ID | 狀態 | 決策 | 理由 |
|---|---|---|---|
| ADR-011 | ACCEPTED | 個人自用 MVP，避免企業級過度設計 | 降低成本與維護負擔 |
| ADR-012 | ACCEPTED | Agent 自主處理一般技術決策，僅四類重大例外需人工確認 | 減少中斷與人工介入 |
| ADR-013 | ACCEPTED | G0～G4 為技術驗證點，非人工簽核；不可執行者如實記錄 | 兼顧自主開發與測試誠實性 |

> 編號對照：RevC 段落的 ADR-011～013 與 RevB 同號但內容不同，引用時須註明 RevB 或 RevC
> （如 ADR-011 RevB＝HTTPS 政策、ADR-011 RevC＝個人自用 MVP）。2026-10-31 之後的新決策自
> ADR-017 起編號，不再重用舊號。

## 實作決策（2026-10-31，Phase 0–4 實作）

| ID | 狀態 | 決策 | 理由／驗證 |
|---|---|---|---|
| ADR-017 | ACCEPTED | 鎖定 AGP 8.13.2、Gradle 8.14.6、Kotlin 2.3.21、JDK 21、compileSdk/targetSdk 36、minSdk 26、Compose BOM 2026.06.01、Room 2.8.5、Media3 1.11.1、OkHttp 4.12.0、Coil 2.7.0 | 最新 AndroidX 需 AGP 9.1/compileSdk 37；以 AAR `aar-metadata.properties` 核對相容上限。驗證：`assembleDebug`、`assembleRelease`、`testDebugUnitTest` 皆成功 |
| ADR-018 | ACCEPTED | Episode identity：`g:<sha256(guid)>`，GUID 缺漏或同 Feed 重複時改用 `e:<sha256(enclosureUrl\|publishedAt)>`；同 GUID/URL/日期完全重複的 item 直接跳過 | 保證可重現、跨更新穩定，且不因 GUID 變更覆寫播放進度；`EpisodeIdentityTest`、`RssParserTest`、`FeedMergePlannerTest`、`SubscriptionRepositoryTest` PASS |
| ADR-019 | ACCEPTED（修訂 ARCHITECTURE 5 MiB） | Feed 大小上限由 5 MiB 提高為 20 MiB；Apple JSON 仍為 1 MiB | 實測 The Daily（Simplecast）Feed 為 20.6 MB，5 MiB 會讓主流節目無法訂閱；parser 仍限制 depth 32、items 5000、單欄位 20k 字元，維持防護 |
| ADR-020 | ACCEPTED | 播放與下載共用 SimpleCache/StandaloneDatabaseProvider；`MediaItem` 與 `DownloadRequest` 使用 `episode.id` 作 custom cache key；播放端 CacheDataSource 只讀 | 避免重複下載與 URL 變更造成 orphan；符合 ADR-013。實機離線播放仍待驗證 |
| ADR-021 | ACCEPTED | 新增 `HttpTransport` 介面，`SafeHttpClient` 為唯一正式實作 | 讓 FeedFetcher/AppleLookupClient 可在 JVM 測試注入假回應，且不降低正式環境的 HTTPS/SSRF/大小限制 |
| ADR-022 | ACCEPTED | `podcasts` 新增 `http_etag`、`http_last_modified`，更新時送條件請求 | 支援 ETag/304，減少流量並保留既有資料；`FeedFetcherTest`、`SubscriptionRepositoryTest`（304）PASS |
| ADR-023 | ACCEPTED | 專案路徑含非 ASCII 時使用 `android.overridePathCheck=true`，並由 `build.gradle.kts` 將 build 目錄導向同磁碟 ASCII 路徑 `E:\PodFlowBuild\<module>` | AGP 8.13 預設拒絕非 ASCII 路徑，且非 ASCII classpath 會讓測試 worker 找不到測試類別。驗證：`testDebugUnitTest`、`assembleDebug`、`assembleRelease` 直接於原路徑成功。風險：AGP 升級可能移除 override 選項，已列入 PENDING_DECISIONS |
| ADR-024 | ACCEPTED | 以 Gradle configuration 預先解析 Robolectric `android-all-instrumented` 並設定 `robolectric.offline=true` | Robolectric 執行期自行下載 SDK jar 會停滯；改由 Gradle 解析可重現且可離線。驗證：`SubscriptionRepositoryTest` 8 項 PASS |
| ADR-025 | ACCEPTED | 專案路徑改為純 ASCII（`E:\MyProjects\PodFlow`）後，所有模組 build 目錄統一導向 `<專案根>\Build\<module>`；若專案路徑再次含非 ASCII，才退回 `E:\PodFlowBuild\<module>` | 產物集中一處，APK／報告易查找與清理；`clean` 一次即可清光。驗證：`assembleDebug` 產出 `Build\app\outputs\apk\debug\app-debug.apk` |
| ADR-026 | ACCEPTED | 個人簽署版採用固定 PKCS12 金鑰與 Actions Secrets，版本號使用 workflow run number | 同一簽章支持覆蓋更新。保留 gradlew 執行權限供 Linux runner 使用，備份與驗證方式見 RELEASE_CHECKLIST |
