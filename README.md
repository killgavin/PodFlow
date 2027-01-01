# PodFlow — Android 原生 Podcast 播放器

個人自用的 Android Podcast MVP：貼上 RSS 或 Apple Podcasts 節目網址即可訂閱、串流播放、
背景播放、離線下載，所有資料只留在本機。

- 規格基準：`docs/SDD.md`（SDD v1.0 RevC, Personal MVP）
- 狀態：Phase 0–4 實作完成，Debug/Release APK 可建置；實機驗證尚未執行（見 `docs/TEST_REPORT.md`）

## 功能

- 訂閱：RSS 2.0 Feed 或 Apple Podcasts 節目分享網址（透過公開 iTunes Lookup API 轉為 RSS）
- 節目與集數列表、下拉/按鈕更新、ETag/304 條件請求
- 播放：Media3 MediaSessionService 單一播放器、背景/鎖屏控制、播放速度、快退/快進、迷你播放器
- 進度：每 10 秒與暫停/結束時保存，重新開啟可續播
- 下載：Media3 DownloadManager，預設僅非計量網路（通常為 Wi-Fi）、可切換允許計量網路、容量顯示、刪除/重試
- OPML 訂閱清單匯出／匯入（只搬訂閱網址）
- 安全：僅 HTTPS（HTTP 自動升級，失敗明確提示）、拒絕本機/私有網域與重導向、XML 禁用 DTD、大小/深度/數量上限
- 錯誤處理：所有失敗皆有中文訊息與可操作提示，訂閱/更新採單一交易，不產生半套資料

## 需求

- Android 8.0（API 26）以上
- 建置：JDK 17+（本專案以 JDK 21 驗證）、Android SDK Platform 36、Build-Tools 36.0.0、Gradle Wrapper 8.14.6
- 版本鎖定：AGP 8.13.2、Kotlin 2.3.21、Compose BOM 2026.06.01、Room 2.8.5、Media3 1.11.1

## 建置

```powershell
# 設定 SDK 路徑（本機檔案，不進版控）
# local.properties: sdk.dir=E\:\\AndroidDev\\sdk

.\gradlew.bat assembleDebug        # 產物位置見下方「建置輸出」
.\gradlew.bat assembleRelease      # 未簽章，僅供檢查建置（見 docs/PENDING_DECISIONS.md）
.\gradlew.bat testDebugUnitTest    # JVM + Robolectric 單元測試
```

> `build.gradle.kts` 會把所有模組的 build 目錄統一導向專案根目錄下的 `Build\<module>`
> （例如 `Build\app`，見 ADR-025），APK 與報告集中一處、方便查找與清理。
> 若專案路徑再次包含非 ASCII 字元，會自動退回同磁碟的 ASCII 路徑 `E:\PodFlowBuild\<module>`；
> `gradle.properties` 的 `android.overridePathCheck=true` 為該情況保留。

### 實機網路整合測試（選用）

```powershell
.\gradlew.bat testDebugUnitTest --tests "com.podflow.app.data.remote.RealNetworkIntegrationTest" -Dpodflow.networkTests=true
```

會實際呼叫 Apple Lookup 並下載 NPR 公開 RSS；預設測試套件會跳過此類測試。

### 建置輸出

build 產物集中於 `Build\<module>`（專案根目錄下）：

- Debug（可安裝，debug 簽章）：`Build\app\outputs\apk\debug\app-debug.apk`
- Release（未簽章，不可安裝）：`Build\app\outputs\apk\release\app-release-unsigned.apk`

## 安裝

1. 將 `app-debug.apk` 傳到手機；本機已複製一份到 `dist\PodFlow-1.0.0-debug.apk`
   （Gradle 原始產出：`Build\app\outputs\apk\debug\app-debug.apk`）
2. 首次安裝需允許「安裝未知來源應用程式」。
3. 開啟 PodFlow → 右下角「＋」→ 貼上 RSS 或 Apple Podcasts 網址 → 訂閱。

已訂閱的 Apple 節目若改用新 RSS 網址，PodFlow 會比對既有網址、別名及重導向終點。
若無法確認同一來源，會顯示來源衝突並保留原訂閱與播放進度。
即使是正式搬遷，若新網址沒有連回已知來源，也會觸發此保護。
4. 點節目 → 點集數右側播放鍵；頂部播放列可展開完整播放器。

App 不需要帳號，不需要網路以外的權限；資料儲存在 App 私有空間，解除安裝即清除。

## 專案結構

```
app/src/main/java/com/podflow/app/
  data/local/        Room entities、DAO、資料庫、DataStore
  data/remote/       Feed URL 正規化、安全性檢查、RSS parser、Apple Lookup
  data/repository/   訂閱/更新交易、合併計畫、設定、播放進度
  playback/          MediaSessionService 與 MediaController 連線
  download/          Media3 下載管理與政策
  ui/                Compose 畫面、導覽、主題、元件
  viewmodel/         各畫面的 ViewModel 與手動 Factory
```

## 文件

- `docs/SDD.md`：需求與驗收基準
- `docs/ARCHITECTURE.md`：模組與資料流
- `docs/DATABASE.md`：Room schema v1
- `docs/TEST_PLAN.md`：測試矩陣
- `docs/TEST_REPORT.md`：實際測試結果
- `docs/TASKS.md`：Phase 與 Gate 狀態
- `docs/DECISIONS.md`：ADR
- `docs/PENDING_DECISIONS.md`：待人工處理事項
- `AGENTS.md`：Coding Agent 規則

## 已知限制

- 未在實機/模擬器驗證（背景播放、鎖屏、下載離線、通知控制）。
- Release 變體沒有簽章設定，產出 `app-release-unsigned.apk`（不可安裝）；請使用 debug APK。
- 純 HTTP Feed 不支援（安全政策）。
- 未提供目錄搜尋、帳號、雲端同步（非 MVP 範圍）。
