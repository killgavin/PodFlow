# Pending Decisions — PodFlow

只列真正未決、需要 Gavin 決定的事項。已解決的歷史項目（實機驗證、簽章金鑰、
GitHub 推送認證、非 ASCII 路徑、Apple Lookup 連線）已於 2027-01-02 文件整理時移除，
紀錄保留在 Git 歷史與 `docs/TEST_REPORT.md`。

更新日期：2027-01-02

## 1. 建置工具升級支援 Java 25（優先度：低）

目前 Gradle 8.14.6 / AGP 8.13 需 JDK 17 建置（Android Studio 內建 Java 25 不相容，
本機另裝 Temurin 17 並存）。升級 Gradle 9.1+ / AGP 9.x 可直接用 Studio 內建 JDK，
但屬工具鏈遷移、AGP 9 有破壞性變更，須當獨立事項處理，不與功能修正疊加。

## 2. RSS 相容性第二批（等真實案例）

相對網址補全、HTTP enclosure 安全升級為 HTTPS：目前未實作。等實際訂閱的節目
踩到再做，不預先擴充。

## 3. 純 HTTP / 私有 IP 來源（已決定不開後門）

2026-12-27 Gavin 決定只聽公開 HTTPS 節目，不開私有 IP／localhost／純 HTTP 後門。
此項為已定案紀錄，非待決；若日後需求改變再重議。
