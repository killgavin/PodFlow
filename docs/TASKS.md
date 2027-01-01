> **RevC 執行規則**：此清單為 Agent 自主連續開發的工作順序。G0～G4 是品質檢查點，**不是人工核准關卡**；不可執行的真機／外部網路驗證如實記錄 `NOT RUN/BLOCKED`，可繼續其他獨立工作。僅 `AGENTS.md` RevC 四類重大例外需要詢問。避免額外 CI/CD、企業級流程與非必要文件。

# TASKS — 階段執行清單（初始狀態：NOT STARTED）

## Phase 0：環境、依賴與可行性
- [x] P0-01 查官方文件、驗證穩定版 Kotlin/AGP/Compose/Media3/Room/Coil/OkHttp 相容性，記錄版本及查證日期
- [x] P0-02 建立 Android Studio Gradle 專案、Version Catalog、README、`.gitignore`
- [x] P0-03 建立 debug APK、模擬器啟動、RSS/audio fixture（APK PASS；模擬器 NOT RUN）
- [x] P0-04 驗證 MediaSessionService/DownloadService 前景服務與權限組合（編譯/Manifest 檢查 PASS；執行期 NOT RUN）
- [x] P0-05 執行 `./gradlew assembleDebug testDebugUnitTest`，存證
**Gate：** APK 可啟動，版本與權限查證紀錄完整。

## Phase 1：RSS 與 Room
- [x] P1-01 Room entities、DAO、schema export、Repository
- [x] P1-02 OkHttp + 安全 XML Parser、URL/重導向/大小限制
- [x] P1-03 新增、刪除、更新訂閱、節目及集數列表
- [x] P1-04 去重／GUID 邊界／離線資料單元測試
**Gate：** T01～T05、T15、T16、T18 中可執行者 PASS。

## Phase 2：播放器
- [x] P2-01 MediaSessionService + 單一 ExoPlayer + MediaController
- [x] P2-02 播放、暫停、seek、速度、迷你播放器
- [x] P2-03 進度持久化、completed、音訊焦點、錯誤處理
- [ ] P2-04 背景／通知／媒體鍵測試（尚未實機驗證，NOT RUN）
**Gate：** T06～T08、T13、T14、T19 可驗證者 PASS。

## Phase 3：離線下載
- [x] P3-01 Media3 DownloadManager/Service、cache/index、下載列表
- [x] P3-02 下載政策、取消／重試／刪除、容量顯示
- [x] P3-03 完整下載離線播放、啟動對帳（程式完成；離線播放實機 NOT RUN）
**Gate：** T09～T11、T17 可驗證者 PASS。

## Phase 4：整合交付
- [x] P4-01 安全／授權／資料隱私稽核
- [x] P4-02 全測試矩陣與 `TEST_REPORT.md`
- [x] P4-03 README 安裝、建置、操作、故障排除
- [x] P4-04 APK 產出、SHA-256、交付清單
**Gate：** 無 P0 阻斷問題；缺真機驗證不得標示完整驗收。

## 每階段更新格式
`Status: NOT STARTED / IN PROGRESS / PASS / BLOCKED`；記錄 commit、變更檔案、建置指令、實際測試結果、ADR、風險、下一步。


## Phase 1 追加：Apple Podcasts URL 轉 RSS（v1.0 修訂 A）
- [x] P1-05 實作 Apple 節目網址 Resolver 與純函式單元測試
- [x] P1-06 實作 iTunes Lookup HTTP/JSON client（mock、限流/逾時/大小與狀態碼）
- [x] P1-07 接入現有 RSS 訂閱流程及錯誤 UI，避免部分寫入
- [x] P1-08 建立包含 alias 表的正式 Room schema v1，驗證跨網址去重、transaction 與進度保留
- [x] P1-09 執行 Apple URL 測試矩陣，完成後方可通過 Phase 1 Gate

## RevB 強制 Gate（未驗證不得宣稱 PASS；可繼續獨立工作）
- **G0 / Phase 0**：依官方相容資訊鎖定 compileSdk、targetSdk、AGP、Gradle、Kotlin、Media3、Room 版本；建置最小專案；檢查 Manifest 權限、依賴與版本鎖定；記錄可重現指令。
- **G1 / Phase 1**：RSS 與 Apple URL/Lookup mock fixture、惡意 URL/redirect/XML 測試、ETag/304、Room schema v1 transaction/去重；實際 Apple API 測試若不可執行標示 BLOCKED。
- **G2 / Phase 2**：單一 Player、MediaSessionService、MediaController、音訊焦點、鎖屏、耳機按鍵、進度保存、服務重建；實機項目無裝置則 NOT RUN。
- **G3 / Phase 3**：共用 cache/DownloadIndex、完整下載後飛航模式播放、下載中斷與恢復、空間不足、取消訂閱後清理與索引對帳。
- **G4 / Phase 4**：Debug APK、Release build 可建置性、授權/權限檢查、測試證據與未驗證項目清單；不可將未執行項目標記 PASS。
- Phase 0 先決定預設僅支援 HTTPS；不得因測試困難擅自放寬明文網路權限。
- 搜尋 Podcast 目錄與需 API Key 的服務不在 MVP；不得將 API 金鑰硬編碼於 APK。

## 執行狀態（2026-10-31）

| 階段 | 狀態 | 證據 |
|---|---|---|
| Phase 0 | PASS | `assembleDebug`、`assembleRelease` 成功；版本鎖定見 ADR-017 |
| Phase 1 | PASS | 69 項 JVM/Robolectric 測試通過（2 項實網測試另以 opt-in 執行亦 PASS）；Apple 真實 Lookup PASS |
| Phase 2 | NOT RUN（程式完成） | MediaSessionService/MediaController 已實作並可建置；鎖屏/媒體鍵/服務重建需實機驗證 |
| Phase 3 | NOT RUN（程式完成） | Media3 DownloadManager 已實作並可建置；飛航模式離線播放需實機驗證 |
| Phase 4 | PASS（建置與文件） | Debug/Release APK、測試報告、ADR、待決事項完成；實機項目仍為 NOT RUN |

Gate 結論：G0 PASS、G1 PASS、G2 NOT RUN（缺實機）、G3 NOT RUN（缺實機）、G4 PASS（建置/文件；
不得宣稱完整驗收）。詳細矩陣見 `docs/TEST_REPORT.md`。

個人發布設定已完成簽章備份、Secrets 與 workflow 推送。本機簽署建置通過。
首次 Actions 手動觸發 BLOCKED，待預設分支包含 workflow。見 TEST_REPORT。
