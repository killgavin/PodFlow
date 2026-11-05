# Pending Human Decisions — PodFlow

本文件集中列出需要人工處理或確認的事項。依 RevC 規則，Agent 已先完成所有可自主執行的工作，
以下項目不影響已完成之原始碼與可建置性，但影響「實機驗證」或「正式發佈」。

更新日期：2026-10-31

---

## 1. 實機／模擬器驗證（優先度：高）

- **問題**：開發環境沒有 Android 實機，也未安裝 Emulator/System Image（需要額外數 GB 下載與
  Hypervisor 設定）。因此所有需要裝置行為的測試無法執行。
- **影響範圍**：背景播放、鎖屏／通知控制、下載於飛航模式播放、進度續播、MediaSession 行為、
  Compose UI 實際排版、邊到邊（edge-to-edge）呈現。
- **已嘗試**：完成 72 項 JVM/Robolectric 測試（70 PASS、2 opt-in 跳過，實網測試另行執行 PASS）、
  `assembleDebug`/`assembleRelease` 成功、AAPT/資源連結成功；以程式碼審查確認 Manifest 權限與
  Service 宣告。未安裝模擬器係因環境與時間成本，且屬非必要企業級流程。
- **建議處理**：在具備 Android 8.0+ 裝置上安裝 `app-debug.apk`，執行 `docs/TEST_PLAN.md`
  T06/T07/T09/T14/T17/T19 與 B01–B10 的裝置項目，將結果回填 `docs/TEST_REPORT.md`。
- **是否影響 APK 建置**：否。**是否影響核心功能**：程式碼已完成，但「真機可用性」未經證實。

## 2. Release 簽章金鑰（優先度：中）

- **問題**：release 變體沒有 signingConfig，產出的是 `app-release-unsigned.apk`（未簽章、無法
  安裝），且沒有正式的 keystore；依安全規則不得由 Agent 自行產生或提交簽章金鑰。
- **影響範圍**：若要長期使用並升級安裝 release APK，需要固定簽章；否則每次換機或重新簽章
  都必須解除安裝（會遺失本機資料）。
- **已嘗試**：`assembleRelease` 成功產出未簽章 APK；未建立任何金鑰檔案。Debug APK 可直接安裝。
- **建議處理**：由使用者在本機以 `keytool` 建立 keystore，放入 `keystore.properties`
  （已列入 `.gitignore`），再於 `app/build.gradle.kts` 設定 `signingConfigs.release`。
- **是否影響 APK 建置**：否（debug APK 可安裝）。**是否影響核心功能**：否。

## 3. GitHub Push 認證（優先度：中）

- **問題**：本機 Git 已設定 `origin https://github.com/killgavin/PodFlow.git`，但推送需要
  GitHub 認證（PAT 或 Git Credential Manager 互動登入）。Agent 不會自行建立或外洩憑證。
- **影響範圍**：若認證失敗，commit 仍保留在本機，GitHub 上不會有最新進度。
- **已嘗試**：見 `docs/TEST_REPORT.md` 與最終回報的實際 push 結果。
- **建議處理**：在使用者環境執行 `git push origin main` 完成登入，或提供已授權的
  Credential Manager 環境。
- **是否影響 APK 建置**：否。**是否影響核心功能**：否。

## 4. 專案路徑含非 ASCII 字元（優先度：低）

- **問題**：專案位於 `E:\我做的程式\PodFlow`。AGP 8.13 預設拒絕非 ASCII 專案路徑，且非 ASCII
  classpath 會讓單元測試 worker 找不到測試類別。
- **影響範圍**：`gradle.properties` 需設定實驗性 `android.overridePathCheck=true`；build 產物
  不在專案內的 `app/build`。
- **已嘗試**：`build.gradle.kts` 在偵測到非 ASCII 路徑時，自動把 build 目錄導向同磁碟的
  `E:\PodFlowBuild\PodFlow\<module>`；`testDebugUnitTest`、`assembleDebug`、`assembleRelease`
  因此可直接在原路徑執行。APK 位於 `E:\PodFlowBuild\PodFlow\app\outputs\apk\`。
- **建議處理**：維持現狀即可；若未來升級 AGP 或遇到工具問題，可將專案移至 ASCII 路徑
  （例如 `E:\Android\PodFlow`）。
- **是否影響 APK 建置**：否。**是否影響核心功能**：否。

## 5. HTTP-only RSS 來源（優先度：低，已依安全規則決定）

- **問題**：基於 `usesCleartextTraffic=false` 與 ADR-011，只支援可升級為 HTTPS 的 Feed；
  純 HTTP Feed 會顯示明確錯誤。
- **影響範圍**：極少數老舊 Podcast 無法訂閱。
- **已嘗試**：自動將 `http://` 升級為 `https://`；失敗時回報 `HTTP_NOT_SUPPORTED`。
- **建議處理**：維持現狀（安全優先）。若確有需求，需人工決定是否允許特定網域明文傳輸。
- **是否影響 APK 建置**：否。**是否影響核心功能**：僅影響少數來源。

## 6. Apple Lookup 真實連線驗證（優先度：低）

- **問題**：Apple iTunes Lookup 的行為已用假 HTTP 傳輸完整測試（成功、404、429、5xx、
  無 feedUrl、id 不符），並以真實 API 成功查詢（collectionId 1200361736）；但是否能從使用
  所在網路連線取決於網路環境。
- **影響範圍**：Apple 網址訂閱功能在受限網路（例如封鎖 Apple 網域）可能失敗。
- **已嘗試**：`RealNetworkIntegrationTest` 實測成功（見 `docs/TEST_REPORT.md`）。
- **建議處理**：若所處網路封鎖 Apple，改用 RSS 網址訂閱。
- **是否影響 APK 建置**：否。**是否影響核心功能**：替代路徑（RSS）可用。