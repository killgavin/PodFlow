# RELEASE_CHECKLIST

- [ ] P0 功能與測試矩陣完成，無阻斷缺陷
- [ ] Android 權限、背景播放與通知行為真機驗證
- [ ] 飛航模式離線播放與刪除下載驗證
- [ ] 依賴授權、Feed 使用規範與隱私檢查
- [ ] Debug APK 或經授權簽署的 Release APK 產出
- [ ] 記錄 APK SHA-256、版本號、commit、建置工具版本
- [ ] README、TEST_REPORT、DECISIONS、已知限制完整
- [ ] 本專案預設僅側載個人使用，不執行公開上架；若未來涉及重大風險、費用或重大架構變更，依 RevC 人工確認邊界處理

## 個人簽署版

本機金鑰為 `%USERPROFILE%\podflow-release.keystore`，別名為 `podflow`。
同名的 `.dpapi` 檔由目前 Windows 帳號在這台電腦解密。兩份檔案均已備份到
文件資料夾的 `PodFlow-signing-backup`。同一台電腦的備份無法單獨應付整機遺失，
請另外保管金鑰與可跨裝置還原的密碼備份。勿將金鑰或密碼加入 Git。

在 GitHub 儲存庫的 Actions Secrets 確認 `PODFLOW_KEYSTORE_BASE64`、
`PODFLOW_KEYSTORE_PASSWORD`、`PODFLOW_KEY_ALIAS`、`PODFLOW_KEY_PASSWORD`。
當 `main` 包含 `.github/workflows/build.yml` 後，推送至 main 會自動發布。
手動執行時在 Actions 選擇 Build and Release、Run workflow 與目標分支。
在 Releases 核對 APK 名稱，再使用 Android SDK 的 `apksigner verify --print-certs`
核對 SHA-256 指紋 `1a5889b2b4c3f56c2d27277605367e94f8d0f9ea9914742a38319a7dfafc9007`。

首次從 Debug 版切換前先匯出 OPML。OPML 只保留訂閱網址，移除舊版會清除播放進度
與下載內容。安裝簽署版後匯入 OPML，後續可在設定頁按「檢查更新」。
