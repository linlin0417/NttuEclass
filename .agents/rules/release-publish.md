---
description: 發布或推送新版本時自動遞增版本號、驗證建置與套件並上傳至 Google Play 內部測試軌道
---

# 自動發版與 Google Play 內部測試上傳規則

當使用者提到「發布新版本」、「推送新版本」、「發版」或類似指令時，必須依序執行下列步驟，不得跳過任何驗證或安全檢查。

## 觸發條件
- 使用者明確要求發布新版本、推送新版本、發版或上傳新版本至 Google Play。
- 預設目標軌道為 Google Play 內部測試（`internal`），除非使用者明確指定其他軌道。

## 強制執行流程

1. **遞增版本號與更新版本說明**
   - 依 SemVer 規則更新 `app/build.gradle.kts` 中的 `versionName` 與 `versionCode`。
   - 編碼公式：`versionCode = Major * 10000 + Minor * 100 + Patch`（嚴格單調遞增，必須大於上一版）。
   - 若使用者未指定升級級別，預設將 `Patch` 加 1。
   - 同步更新 `app/src/main/play/release-notes/zh-TW/default.txt`（繁體中文、500 字內、禁止 Emoji），簡述本版主要變更。

2. **檢查建置設定、套件與執行測試**
   - 確認 `gradle/libs.versions.toml` 與 `app/build.gradle.kts` 中之相依套件、R8、Baseline Profile、Gradle Play Publisher 設定正常。
   - 執行單元測試：`.\gradlew.bat testDebugUnitTest --console=plain`，確保全數通過。
   - 若有相依套件或編譯錯誤，須先修正並重新測試通過後才可上傳。

3. **資安與機密檔案檢查**
   - 確認 `play-service-account.json`、`keystore.properties`、`*.jks`、`*.keystore`、`.antigravity/` 與 `Profiler_File/` 均受 `.gitignore` 保護且未被加入 Git staging。
   - 嚴禁輸出、記錄或提交任何私鑰與簽章密碼內容。

4. **建置並上傳 Release App Bundle 至 Google Play 內部測試**
   - 確認專案根目錄存在 `play-service-account.json` 與 `keystore.properties`。
   - 執行 `.\gradlew.bat publishReleaseBundle --console=plain`，將已簽章之 Release AAB 與 `zh-TW` 版本說明上傳至 `internal` 軌道。
   - 若 Google Play API 回報草稿應用程式限制（例如僅允許 `draft` 狀態），改以 `.\gradlew.bat publishReleaseBundle --release-status=draft --console=plain` 重試並於回報中明確標註。
   - 若遇到權限或憑證錯誤（401 / 403 / 404），立即停止並清楚回報錯誤訊息，不得嘗試繞過或盲目重試。

5. **提交並推送至遠端 Git 儲存庫**
   - 執行 `git status --short`，確認無任何機密檔案或暫存檔被納入。
   - 僅 stage 此次版本與變更相關檔案。
   - 依 Conventional Commits 規範提交（繁體中文主旨、動詞開頭、結尾不加句號、禁止 Emoji），例如：
     - `chore(release): 發布 v2.0.1 (20001) 至 Google Play 內部測試`
   - 執行 `git push origin main`。

6. **完成回報**
   - 以純文字格式回報以下資訊（禁止使用 Emoji）：
     - 新版 `versionName` 與 `versionCode`
     - 測試結果（通過數量 / 失敗數量）
     - Google Play 上傳軌道、發布狀態（`COMPLETED` 或 `DRAFT`）
     - AAB 輸出路徑與檔案大小
     - Git commit hash 與推送狀態
