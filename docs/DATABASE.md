# DATABASE — Room v1.0

## Schema v1

### podcasts
| 欄位 | 型別 | 約束 |
|---|---|---|
| id | TEXT | PK，UUID |
| feed_url | TEXT | NOT NULL，原始使用者輸入或最後可用網址 |
| feed_url_canonical | TEXT | NOT NULL，UNIQUE |
| title | TEXT | NOT NULL |
| author | TEXT | nullable |
| description | TEXT | nullable |
| image_url | TEXT | nullable |
| subscribed_at | INTEGER | NOT NULL，epoch ms |
| last_fetched_at | INTEGER | nullable |
| last_fetch_status | TEXT | nullable（OK / NOT_MODIFIED / ERROR:…） |
| http_etag | TEXT | nullable，ETag 條件請求 |
| http_last_modified | TEXT | nullable，Last-Modified 條件請求 |

### episodes
| 欄位 | 型別 | 約束 |
|---|---|---|
| id | TEXT | PK，UUID |
| podcast_id | TEXT | NOT NULL，FK podcasts.id ON DELETE CASCADE |
| identity_key | TEXT | NOT NULL |
| guid | TEXT | nullable |
| title | TEXT | NOT NULL |
| description | TEXT | nullable |
| audio_url | TEXT | NOT NULL |
| published_at | INTEGER | nullable |
| duration_ms | INTEGER | nullable |
| image_url | TEXT | nullable |
| playback_position_ms | INTEGER | NOT NULL DEFAULT 0 |
| completed | INTEGER | NOT NULL DEFAULT 0 |
| last_played_at | INTEGER | nullable |

索引：UNIQUE(podcast_id, identity_key)、INDEX(podcast_id, published_at)、INDEX(last_played_at)。

### download_records
| 欄位 | 型別 | 約束 |
|---|---|---|
| episode_id | TEXT | PK、FK episodes.id ON DELETE CASCADE |
| requested_at | INTEGER | NOT NULL |
| last_known_state | TEXT | NOT NULL（僅 UI 快照） |

### Settings
DataStore Preferences：`playback_speed`（1.0）、`seek_back_seconds`（15）、`seek_forward_seconds`（30）、`allow_metered_downloads`（false）。

## 寫入規則

- RSS 更新僅更新遠端 metadata，不覆寫 `playback_position_ms`、`completed`、`last_played_at`。
- feed_url_canonical 正規化：scheme/host 小寫、去預設埠、移除 fragment；保留 path 大小寫與 query（可能具識別性）；不任意移除尾斜線。重導向的最終 URL 可保留為 metadata，不能無條件改寫唯一鍵。
- episode identity：優先 GUID；同 Feed GUID 重複時使用 enclosure URL + publishedAt 作可重現替代鍵；對同一集多個候選鍵需保守避免誤合併。實作及測試必須固定演算法並記錄 ADR。
- 取消訂閱需先透過 DownloadManager 清理其下載，再刪除 Room 相關資料；部分失敗須有可重試對帳流程。
- DB schema version 初始為 1，匯出 schema JSON 到版本控制；任何變更必須有 Migration 和測試，禁止 production fallbackToDestructiveMigration。
- Media3 DownloadIndex 是下載進度的權威來源；Room download_records 只作關聯／請求快照。


## Apple URL 別名與遷移（v1.0 修訂 A）
- 新增 `podcast_source_aliases`：`id TEXT PK(UUID)`、`podcast_id TEXT NOT NULL FK podcasts(id) ON DELETE CASCADE`、`source_type TEXT NOT NULL`（`APPLE_COLLECTION_ID` / `FEED_URL`）、`source_value TEXT NOT NULL`、`created_at INTEGER NOT NULL`；UNIQUE(source_type,source_value)，index(podcast_id)。
- 正式初始 Room schema version=1，包含 podcast_source_aliases；專案尚未發布，無須建立虛構 v1→v2 migration。若存在僅供開發的測試資料庫，可明確確認後重建；正式發版後任何 Schema 變更均需非破壞性 Migration 與測試。
- Apple ID 儲存為十進位字串（避免溢位/格式誤判）；feed alias 儲存正規化 URL。若別名衝突且指向不同 podcast，交易回滾並回報衝突，不得自動合併。

## RevB 資料一致性規範
- `podcasts` 以本機 UUID 作主鍵；Apple collectionId 僅為來源別名，禁止作為主鍵。
- 來源別名表須對 `(source_type, normalized_value)` 建 UNIQUE；關聯 podcast UUID，所有訂閱、別名寫入同一 transaction。
- 正規化後 Feed URL 優先比對既有 podcast；Apple ID alias 為輔助，不確定是否同一節目時不自動合併。
- Episode 使用本機 UUID；同一 Feed 的 GUID 可能缺漏或重複，使用 GUID、enclosure URL 與發佈日期的保守匹配策略，遇衝突保留既有播放進度並回報。
- Media3 DownloadIndex 為下載狀態唯一權威，Room 僅記錄 Episode 對應關係與顯示用欄位；不得建立互相矛盾的下載狀態副本。
- Feed 更新應以 transaction upsert，HTTP 304 或更新失敗時保留既有訂閱、集數與播放進度。
