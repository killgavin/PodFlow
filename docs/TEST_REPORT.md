# TEST_REPORT — PodFlow

日期：2026-10-31
開發基準：SDD v1.0 RevC（Personal MVP）
測試負責人：Coding Agent（自動化執行）

## 1. 環境

| 項目 | 值 |
|---|---|
| OS | Windows 10/11（`E:\我做的程式\PodFlow`，非 ASCII 路徑） |
| JDK | Temurin 21.0.13（`E:\AndroidDev\jdk`） |
| Gradle | 8.14.6（wrapper） |
| AGP / Kotlin / KSP | 8.13.2 / 2.3.21 / 2.3.13 |
| Android SDK | platform android-36、build-tools 36.0.0、platform-tools |
| 手機／模擬器 | **無**（未安裝 Emulator/System Image） |
| 網路 | 可用；Apple Lookup 與公開 RSS 可連線 |

## 2. 指令與結果摘要

```
.\gradlew.bat testDebugUnitTest
  → BUILD SUCCESSFUL，72 tests：70 PASSED / 2 SKIPPED（實網測試預設跳過）

.\gradlew.bat testDebugUnitTest --tests "*RealNetworkIntegrationTest" -Dpodflow.networkTests=true
  → BUILD SUCCESSFUL，2 PASSED（真實 Apple Lookup + 真實 RSS）

.\gradlew.bat assembleDebug assembleRelease
  → BUILD SUCCESSFUL（release 亦通過 lintVitalRelease）
```

測試類別與數量（全部 PASS）：

| 測試類別 | 數量 | 涵蓋 |
|---|---|---|
| FeedUrlTest | 5 | URL 正規化、HTTP 升級、scheme 判定 |
| UrlSafetyTest | 6 | localhost/私有 IP/userinfo/非法 scheme |
| ApplePodcastUrlResolverTest | 5 | Apple URL 解析、`?i=`、偽裝 host、輸入分類 |
| AppleLookupClientTest | 10 | Lookup 成功/404/429/5xx/無 feedUrl/id 不符/非 podcast/JSON 錯誤/超大/非 HTTP feed |
| EpisodeIdentityTest | 3 | GUID/fallback 鍵、重複解析 |
| FeedMergePlannerTest | 5 | 新增/更新/不變/重複/改 GUID |
| RssParserTest | 11 | iTunes RSS、DTD、malformed、非 RSS、無 audio、重複 GUID、大小/數量上限 |
| FeedFetcherTest | 9 | 200/304/404/空 body/非 XML/HTTP 升級/HTTP-only 錯誤 |
| SafeHttpClientTest | 2 | 明文 HTTP 拒絕、本機/私有位址拒絕（正式 transport） |
| SubscriptionRepositoryTest | 10 | 訂閱、去重、alias、304、更新保留進度、網路失敗、alias 衝突、取消訂閱 cascade |
| FormattersTest | 4 | 時間/長度/容量格式 |
| RealNetworkIntegrationTest | 2 | 真實 Apple Lookup、真實 NPR RSS（opt-in） |

Robolectric 以 `@Config(sdk = [34])` + in-memory Room 執行；SDK jar 由 Gradle 預先解析
（ADR-024），不依賴執行期下載。

## 3. 測試矩陣（TEST_PLAN.md）

### 3.1 T01–T20

| ID | 狀態 | 證據／說明 |
|---|---|---|
| T01 | PASS | `RssParserTest` 解析 iTunes 擴充；`RealNetworkIntegrationTest` 實際下載 NPR RSS 並解析出集數 |
| T02 | PASS | `SubscriptionRepositoryTest.subscribing the same feed twice keeps a single podcast` |
| T03 | PASS | `RssParserTest`：DTD/ENTITY、malformed、非 RSS、超大、超量 items 皆安全拒絕 |
| T04 | PASS | `SubscriptionRepositoryTest`：500 與 NETWORK 失敗後節目、集數、播放進度保留 |
| T05 | PASS | `EpisodeIdentityTest`、`RssParserTest`（重複/缺漏 GUID）、`FeedMergePlannerTest` |
| T06 | NOT RUN | 需實機（鎖屏/切 App 播放）；程式碼完成、可建置 |
| T07 | NOT RUN | 需實機／藍牙耳機（媒體鍵、音訊焦點） |
| T08 | NOT RUN | 需實機（重啟後續播）；進度保存邏輯已實作於 PlaybackService |
| T09 | NOT RUN | 需實機飛航模式驗證離線播放 |
| T10 | NOT RUN | 需實機／Media3 下載中斷情境 |
| T11 | NOT RUN | 需實機（DownloadIndex 與檔案清理） |
| T12 | PASS | 初始 schema v1 已匯出 `app/schemas/.../1.json`；尚無 v2，無 Migration 需求 |
| T13 | NOT RUN | 音訊 403/404 需裝置播放驗證；HTTP 錯誤分類已完成單元測試 |
| T14 | NOT RUN | 旋轉/切換畫面需實機 |
| T15 | NOT RUN | DB cascade 已由 `unsubscribe cascades episodes and aliases` 驗證；Media3 檔案清理需實機 |
| T16 | PASS | `refresh merges new episodes and preserves playback progress` |
| T17 | NOT RUN | 計量網路政策已實作（ConnectivityManager + 設定），需實機驗證 |
| T18 | NOT RUN | 無 enclosure／非 HTTPS／私有位址皆已測試；302 重導向鏈需 HTTPS 測試伺服器，未端到端驗證 |
| T19 | NOT RUN | 通知列/鎖屏控制需實機 |
| T20 | PASS | debug 與 release APK 均建置成功；release 未簽章（限制已記錄） |

### 3.2 Apple Podcasts URL（A01–A12）

| ID | 狀態 | 證據 |
|---|---|---|
| A01 | PASS | `apple url resolves through lookup and later rss url deduplicates` |
| A02 | PASS | `episode id is not used as show id` |
| A03 | PASS | 同上（Apple → RSS 去重）；進度保留由 T16 測試證明 |
| A04 | PASS | `rejects lookalike hosts and malformed paths` |
| A05 | PASS | `AppleLookupClientTest` 空結果/無 feedUrl/id 不符/無效 JSON |
| A06 | PASS | 429 遵守 Retry-After、5xx 三次後失敗；timeout/network 分支共用同一重試邏輯（未以真實逾時模擬） |
| A07 | PASS | `FeedFetcherTest` HTML/無效 XML → INVALID_FEED；repository 失敗不寫入 |
| A08 | PASS | `apple alias conflict never merges two podcasts` |
| A09 | PASS | Robolectric in-memory Room v1：建表、交易、去重、進度保留 |
| A10 | PASS | 超大 JSON → APPLE_INVALID_RESPONSE；非 HTTP(S) feedUrl 拒絕；SSRF 檢查於 SafeHttpClient |
| A11 | PASS | `RealNetworkIntegrationTest`：實際 `itunes.apple.com/lookup?id=1200361736` 取得成功 HTTPS Feed |
| A12 | PASS | `APPLE_NO_FEED` 明確提示改用 RSS；未逐一驗證各國目錄差異 |

### 3.3 RevB 補充（B01–B10）

| ID | 狀態 | 證據 |
|---|---|---|
| B01 | PASS | HTTP-only 來源 → `HTTP_NOT_SUPPORTED` 且訊息含 HTTPS 指引 |
| B02 | PASS | `?i=`、國碼、slug、尾斜線/無尾斜線解析測試 |
| B03 | PASS | 429/5xx/無 feedUrl/錯誤 id 分類正確，不建立訂閱 |
| B04 | PASS | 明文、localhost、私有 IP、非 HTTP(S) 一律拒絕（正式 transport 測試） |
| B05 | PASS | DTD/XXE、malformed、超大（>20 MiB 上限）、超量 items 拒絕 |
| B06 | PASS | 條件標頭送出、304 不更新資料（`FeedFetcherTest`、`SubscriptionRepositoryTest`） |
| B07 | PASS | 重複 GUID、feed URL 變更、Apple/RSS 同源去重 |
| B08 | NOT RUN | 共用 SimpleCache/DownloadIndex 已實作；離線播放需實機 |
| B09 | NOT RUN | 耳機拔除/媒體鍵/Service 重建需實機 |
| B10 | NOT RUN | DB cascade PASS；DownloadIndex/檔案對帳需實機 |

## 4. Gate 結果

| Gate | 結果 | 說明 |
|---|---|---|
| G0 | PASS | 工具鏈、版本鎖定（ADR-017）、Manifest 權限、debug/release 建置 |
| G1 | PASS | RSS/Apple/Lookup/Room/去重/304 測試 + 真實 API 驗證 |
| G2 | NOT RUN | 程式與建置完成；鎖屏、媒體鍵、Service 重建缺實機 |
| G3 | NOT RUN | 程式與建置完成；離線播放、下載中斷、容量/清理缺實機 |
| G4 | PASS（建置/文件） | APK、SHA-256、測試報告、ADR、待決事項；**不宣稱完整驗收** |

## 5. 已知落差／風險

1. 所有 device 級測試未執行，不得視為已驗證。
2. Release APK 未簽章，無法安裝（`docs/PENDING_DECISIONS.md` 第 2 項）；請使用 debug APK。
3. 重導向鏈（302 → 私有位址）未以 HTTPS 測試伺服器端到端模擬；每一跳的檢查邏輯已實作。
4. Apple Lookup 地區差異未逐一驗證；失敗時提供 RSS 手動輸入。
5. 播放器/下載的執行期行為（MediaController 執行緒、下載前景服務）僅通過編譯與靜態檢查。
6. 專案路徑已於 2026-11-05 改為純 ASCII（`E:\MyProjects\PodFlow`）；build 目錄目前由 `build.gradle.kts` 統一導向 `<專案根>\Build\<module>`（ADR-025）。以下 2026-10-31 的產出紀錄是當時非 ASCII 路徑下的結果。

## 6. 建置產出（2026-10-31）

| 產物 | 路徑 | 大小 | SHA-256 |
|---|---|---|---|
| Debug APK | `E:\PodFlowBuild\app\outputs\apk\debug\app-debug.apk` | 24,419,395 bytes | `BD539EDCDD1CCAB4A5C7F58D0614296D4B4D647EADE5B8138556B4FF42203077` |
| Release APK（未簽章） | `E:\PodFlowBuild\app\outputs\apk\release\app-release-unsigned.apk` | 17,173,597 bytes | `47A60CF7AAD0CCA4A213FA893C0CEC1DCD59600495CF2D32FE888FA9D2CA8CE6` |

- Room schema v1 已匯出：`app/schemas/com.podflow.app.data.local.PodFlowDatabase/1.json`（10,997 bytes）。
- 上表路徑為 2026-10-31 的實際位置；`E:\PodFlowBuild` 已停用，現行輸出路徑為
  `Build\app\outputs\apk\...`（`build.gradle.kts` 統一設定，ADR-025）。
- Release APK 未簽章，無法直接安裝；需要正式 keystore（見 `docs/PENDING_DECISIONS.md`）。
- Debug APK 簽章驗證（`apksigner verify --print-certs`）：PASS，簽署者 `CN=Android Debug`，
  憑證 SHA-256 `9FE7CA0387C36BBAEA86398DC3F29CC6DCF0BDC55F36253F66213D256E872E10`。
- Release APK 簽章驗證：`DOES NOT VERIFY`（預期，未簽章）。
- 本機另留存安裝用副本：`dist\PodFlow-1.0.0-debug.apk`（`dist/` 不進版控）。
- 最終重跑（`cleanTest testDebugUnitTest --no-daemon --offline`）：72 tests、0 failures、2 skipped。

## 7. 建置輸出位置調整（2026-11-05）

- `build.gradle.kts` 改為一律把各模組 build 目錄導向 `<專案根>\Build\<module>`（ADR-025）；
  `E:\PodFlowBuild` 不再使用，`app\build` 與 `build\` 也不再產生。
- 驗證環境：`E:\MyProjects\PodFlow`（純 ASCII 路徑）、JAVA_HOME=`E:\AndroidDev\jdk`（Temurin 21.0.13）。
- 驗證結果：
  - `gradlew :app:assembleDebug` → PASS；產出 `Build\app\outputs\apk\debug\app-debug.apk`
    （24,419,395 bytes，SHA-256 `BD539EDCDD1CCAB4A5C7F58D0614296D4B4D647EADE5B8138556B4FF42203077`，與舊產物一致）。
  - `gradlew :app:assembleRelease` → PASS；產出 `Build\app\outputs\apk\release\app-release-unsigned.apk`
    （17,173,597 bytes，SHA-256 `0C339DE1AD02A664E314229BEC034D747AA73B02160A5C892351311E4E31BD49`）。
  - `gradlew :app:testDebugUnitTest` → PASS；72 tests、0 failures、2 skipped，測試結果位於
    `Build\app\test-results`，Robolectric 在新的 build 目錄下可正常載入測試類別。
## 8. 圓桌第一批修正（2026-12-27）

- 新增/更新測試：SafeHttpClient 真實 transport 304、FeedFetcher http 失敗保留原因、
  RssParser 重複 GUID 換序與 enclosure 候選、FeedMergePlanner 舊資料列換序對齊、
  SubscriptionRepository 重導向去重（C→B 與已知 alias）、Opml 往返。
- 執行環境無 JDK（`java` 不存在、`/usr/lib/jvm` 無可用 JDK）且無 Android SDK；
  依指示未自行下載工具鏈。`./gradlew :app:testDebugUnitTest`：**NOT RUN**。
- 實機驗證（背景播放、通知、下載 requirements 切換、OPML 檔案選擇器）：**NOT RUN**，
  待 Gavin 在 Windows/Android 環境建置與實測後補記，不得以本節視為 PASS。

## 9. RSS 與 Apple 訂閱回歸驗證（2027-01-02）

Codex 在 Windows、JDK 17、Android SDK 36 執行，Room 測試使用 Robolectric API 34。

- T03、T18、A08、B07 **PASS**。執行 `./gradlew.bat :app:testDebugUnitTest :app:assembleDebug`，78 項通過、2 項網路測試略過，Debug APK 建置成功。
- `./gradlew.bat :app:testDebugUnitTest "-Dpodflow.networkTests=true"` **PASS**，80 項通過、0 失敗、0 略過，包含 Apple Lookup 與 NPR RSS。報告位於 `Build/app/reports/tests/testDebugUnitTest/index.html`。
- `& "$env:ANDROID_HOME/build-tools/36.0.0/apksigner.bat" verify --verbose Build/app/outputs/apk/debug/app-debug.apk` **PASS**，v2 簽章有效。
- 實機安裝與啟動 **NOT RUN**。ADB 無連線裝置，連接 Android 裝置後可依 README 驗證。

## 個人簽署版 1.0.1（c096503）

- R01 **PASS**。原檔及備份以 `keytool -list -alias podflow` 驗證均為 PrivateKeyEntry，憑證指紋一致。
- R02 **PASS（本機）**。GitHub Actions Secrets 列出四個必要名稱，Git 記錄 gradlew 為 100755。
  設定簽章環境變數及版本後執行 `./gradlew.bat --no-daemon :app:testDebugUnitTest :app:assembleRelease`。
  78 項通過、2 項網路測試略過、0 失敗，BUILD SUCCESSFUL。
- R03 **PASS（本機）**。以 Android SDK 36.0.0 執行 `apksigner verify --print-certs Build/app/outputs/apk/release/app-release.apk`，
  簽章有效，憑證指紋與 R01 一致。versionCode 1，APK SHA-256 為
  `5FE0227B50615344D32EB99455DC74C842EBB4FE1F2D59792EACA5E8403796FF`。
- R02 **BLOCKED（GitHub）**。對 fix/roundtable-batch1 呼叫 workflow_dispatch 回傳 HTTP 404，
  預設分支 main 尚無 build.yml。R03 遠端 Release 與實機安裝 **NOT RUN**。

## 10. 正式發布與實機驗證（2027-01-02，取代上方 NOT RUN 狀態）

上方各節的 NOT RUN 為當時環境紀錄，保留作歷史；現況以本節為準。

- 單元測試：78 項通過、2 項網路測試略過；開網路測試 80 項全過（Windows、JDK 17）。
- GitHub Actions 首次執行因 Maven Central HTTP 429 中斷，重跑同一 run 後
  測試、簽署建置、發布均成功，Release v1.0.1 發布（versionCode 1）。
- Release APK 已下載驗證：SHA-256 與 GitHub 紀錄一致、簽章有效、
  憑證與本機備份相符。
- 實機冒煙：Gavin 於 2027-01-02 回報通過、目前正常，正式簽章版已安裝。
- 未逐項驗證：藍牙耳機媒體鍵、計量/非計量網路切換下載暫停續傳、
  通知權限拒絕情境——日常使用遇到問題再修。
