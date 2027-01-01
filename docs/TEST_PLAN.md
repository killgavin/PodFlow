# TEST_PLAN — Android Podcast v1.0

## 狀態定義
PASS=已執行且符合預期；FAIL=已執行且不符；BLOCKED=環境或依賴阻擋；NOT RUN=尚未執行。不得憑推測填 PASS。

## 測試矩陣
| ID | 層級 | 情境 | 預期 |
|---|---|---|---|
| T01 | unit/integration | 有效 RSS（含 iTunes 擴充） | 正確顯示節目與音訊集數 |
| T02 | integration | 重複 Feed URL | 不重複訂閱 |
| T03 | unit | 惡意 DTD、無效 XML、超大 Feed | 安全拒絕且不閃退 |
| T04 | integration | 更新時網路斷線 | 舊資料與播放進度保留 |
| R01 | signing | 用 keytool -list -alias podflow 驗證原檔及備份，核對憑證 SHA-256 |
| R02 | CI | 核對 Actions Secrets 名稱及 git ls-files -s gradlew 的 100755 權限，執行 workflow 並檢查測試與建置結果 |
| R03 | release | 核對最新 Release 的標籤與 APK 檔名，以 apksigner verify --print-certs 比對 R01 憑證 |
| T05 | unit | GUID 缺漏、重複、變更 | 穩定去重，避免錯誤合併 |
| T06 | device | 鎖屏、切 App、返回 | 播放不中斷，畫面狀態一致 |
| T07 | device | 藍牙／耳機媒體按鍵、拔除 | 正確暫停／恢復及音訊焦點 |
| T08 | integration/device | 播放 45 秒後退出重啟 | 續播進度在最近保存點附近 |
| T09 | device | 下載完成後飛航模式 | 完整離線播放 |
| T10 | integration | 下載中斷與重新啟動 | 狀態可追蹤，重試正常 |
| T11 | integration | 刪除下載 | 索引及儲存空間清理 |
| T12 | migration | DB v1 → 下一版測試遷移 | 訂閱與進度不遺失；v1 初版驗證 schema 匯出 |
| T13 | unit/integration | 音訊 403/404 | 顯示錯誤，可重試 |
| T14 | device | 旋轉／切換畫面 | 單一播放器，不重啟播放 |
| T15 | integration | 取消訂閱時含下載 | 確認後清除關聯下載及資料 |
| T16 | unit | RSS 更新修改 title/audioUrl | 保留進度與 completed |
| T17 | device | 行動網路下載預設關閉 | 不在計量網路自動下載 |
| T18 | integration | 重導向、超時、無 enclosure | 安全處理且不閃退 |
| T19 | device | 通知列與鎖屏控制 | 播放、暫停、seek 正常 |
| T20 | build | debug/release 建置 | 成功；簽署限制如實標示 |

## 執行要求
- Unit tests：RSS fixture、canonical URL、episode identity、ViewModel、進度判定。
- Instrumentation：Room DAO/交易、Media3 下載索引整合（依測試環境可用性）。
- 真機測試：T06/T07/T09/T14/T17/T19，至少一台 Android 裝置；缺裝置標記 BLOCKED/NOT RUN。
- 輸出 `docs/TEST_REPORT.md`：日期、commit、SDK/裝置、指令、結果、失敗證據、已知限制。


## Apple Podcasts URL 測試矩陣（v1.0 修訂 A）
| ID | 測試 | 預期 |
|---|---|---|
| A01 | 有效 Apple 節目 URL（含國碼、slug、id） | Lookup→RSS→訂閱成功 |
| A02 | URL 含 `?i=episodeId` | 取節目 id，不誤取 episode id |
| A03 | Apple 與原 RSS 先後訂閱 | 僅一個 podcast，播放進度保留 |
| A04 | 無效 host、偽裝 host、缺 id、非法 id | 拒絕且不呼叫 Lookup |
| A05 | Lookup 空結果、無 feedUrl、id 不符、無效 JSON | 分類錯誤、可手動輸入 RSS |
| A06 | 429、5xx、逾時、斷線 | 有界重試，不閃退、不新增訂閱 |
| A07 | Lookup 有 feedUrl 但 RSS 404、HTML 或 XML 無效 | 不新增訂閱，保留舊資料 |
| A08 | Apple ID alias 衝突/同 RSS 多入口 | 不覆寫/不錯誤合併，交易回滾或安全去重 |
| A09 | Room 初始 schema v1（含 alias） | 新建資料庫完整建表、交易去重、進度保留 |
| A10 | 超大 JSON、重導向到內網或非 HTTP(S) | 安全拒絕 |
| A11 | 真實 Apple 節目連結整合測試 | 實際取得公開 RSS；若環境無網路，標示 BLOCKED 而非 PASS |
| A12 | Apple Lookup 地區差異或無公開 RSS | 明確提示不可自動訂閱，提供 RSS 手動入口 |

## RevB 補充測試矩陣與結果規範
| ID | 測試 | 預期 |
|---|---|---|
| B01 | HTTP RSS 嘗試 HTTPS 升級失敗 | 拒絕明文，顯示可操作提示 |
| B02 | Apple `?i=`、國碼、slug、尾斜線 | 只以合法節目 id 解析 |
| B03 | Apple Lookup 429/timeout/無 feedUrl/錯誤 ID | 有界重試，錯誤分類，不建立空訂閱 |
| B04 | URL redirect 指向 localhost、私有 IP、非 HTTP(S) | 每跳拒絕，無資料寫入 |
| B05 | XML DTD/XXE、解壓炸彈、超量 items | 安全拒絕，不覆寫既有資料 |
| B06 | RSS ETag/Last-Modified 與 304 | 不重複更新，舊資料保留 |
| B07 | 重複 GUID、Feed URL 變更、Apple/RSS 同源 | 不誤合併、不遺失進度 |
| B08 | 播放器與 DownloadManager 使用共用 cache | 下載完成後飛航模式可播放 |
| B09 | 耳機拔除、媒體鍵、音訊焦點、Service 重建 | 符合 Android 行為且不遺失進度 |
| B10 | 取消訂閱、取消下載、磁碟不足 | DownloadIndex 與快取對帳、無孤兒檔案 |

每個 Gate 使用 `PASS / FAIL / BLOCKED / NOT RUN`，並記錄裝置、SDK、指令、日誌位置、時間與責任人；沒有證據不得填 PASS。

## RSS 與 Apple 訂閱回歸測試

執行 `./gradlew.bat :app:testDebugUnitTest`。

- T03、T18（RssParserTest）多行 item 的 XML 宣告須從首字元開始，略過封面後選第一個有效音訊，無效 XML 仍須拒絕。
- A08、B07（SubscriptionRepositoryTest）同 Apple ID 改指未知 Feed 時回報 `FEED_CONFLICT`，節目、進度、集數和別名維持原值。新網址重導向至原 Feed 時只保留一筆訂閱並記錄新別名。
