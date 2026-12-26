# AI Quota Monitor Widget v1.0.0

## GitHub 上傳與雲端打包步驟（不需 Android Studio）

GitHub Actions 會在 Ubuntu Runner 完成單元測試、正式 APK 簽章與發布。原有 Worker、App 及 Widget 不需要修改。

1. **建立公開 Repo、上傳完整專案。** 在 GitHub 建立空的 Public Repository（例如 `ai-quota-monitor-android`，不要先初始化 README）。解壓後進入 `ai-quota-monitor-android` 目錄，將內部的全部專案檔案上傳到 Repo 根目錄，包含隱藏的 `.github/workflows/build-apk.yml`、`.gitignore` 和 `gradle/wrapper/gradle-wrapper.jar`；不要把外層 ZIP 或整個資料夾當成 Repo 的單一檔案。以下可用 Git 或 GitHub Desktop 操作，無需 Android Studio。

   ```powershell
   git init -b main
   git add .
   git diff --cached --name-only
   git commit -m "Initial Android project v1.0.0"
   git remote add origin https://github.com/YOUR_GITHUB_USER/ai-quota-monitor-android.git
   git push -u origin main
   ```

   請先確認暫存清單沒有任何金鑰、密碼或 APK，再提交；將示例 GitHub 使用者名稱改為自己的帳號。如果已經有 Repo，直接提交檔案到其預設分支即可。

2. **建立一次正式簽章 Keystore。** 如果沒有既有正式簽章，使用可執行 `keytool` 的獨立 JDK 17（只需 Java 工具，不需 Android Studio）。例如在 Windows PowerShell 執行下列指令，在使用者家目錄建立 JKS：

   ```powershell
   keytool -genkeypair -v -keystore "$env:USERPROFILE\ai-quota-release.jks" -storetype JKS -alias ai-quota -keyalg RSA -keysize 2048 -validity 10000
   ```

   依提示設定 Keystore 密碼、金鑰資料與 Key 密碼（可以與 Keystore 密碼相同）。若已安裝自己簽章的正式版本，請沿用原 Keystore 和 alias，不要重新產生。請加密備份 Keystore 與密碼，放在 Repo 之外。簽章金鑰遺失就無法以相同簽章升級既有安裝。

3. **設定四個 Repository Secrets。** GitHub Repo → Settings → Secrets and variables → Actions → New repository secret。

   | Secret 名稱 | 內容 |
   |---|---|
   | `KEYSTORE_BASE64` | JKS 完整檔案的 Base64 字串（不是檔案路徑） |
   | `KEYSTORE_PASSWORD` | Keystore 密碼 |
   | `KEY_ALIAS` | 建立金鑰時的 alias，例如 `ai-quota` |
   | `KEY_PASSWORD` | Key 密碼（若與 Keystore 密碼相同也需設定） |

   用 PowerShell 將 Base64 直接複製到剪貼簿，貼至 GitHub Secret，不寫入專案或終端紀錄。若沿用已有 JKS，請改成實際檔案路徑。

   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\ai-quota-release.jks")) | Set-Clipboard
   ```

   貼上並保存 Secret 後可清除剪貼簿：`Set-Clipboard -Value ""`。Base64 不是加密；不可把 Base64 字串、JKS、私鑰或密碼提交到公開 Repo。四個 Secret 缺一不可。Worker URL／API_TOKEN 不需要設定為 GitHub Secrets，仍在 Android App 設定頁自行輸入。

4. **手動測試雲端 Build（可選，但建議首次先做）。** 確保 Repo 的 Actions 已啟用，並允許工作流程使用所指定的 Actions。進入 Actions → Build and release signed APK → Run workflow，選 `main`。即使手動測試也需要四個 Secrets。成功後進入該次執行的 Artifacts，下載 `ai-quota-universal-apk` 並解壓取得已簽章的 `ai-quota-universal.apk`。在分支手動執行只產生 Artifact，不發布 Release。

5. **推送 Tag，正式發布第一版。** 確認目前提交的 App 版本為 `versionCode = 1`、`versionName = "1.0.0"`，執行：

   ```powershell
   git tag v1.0.0
   git push origin v1.0.0
   ```

   推送標籤會自動觸發同一工作流程，測試成功、簽章且 APK 驗證通過後，以 `GITHUB_TOKEN` 建立正式 GitHub Release（自動產生 Release Notes），並附上 `ai-quota-universal.apk`。不需另行建立 Release 或 Personal Access Token。若組織或 Repo 的 Actions 政策阻擋寫入，需允許該工作流程使用 `contents: write`。

6. **安裝與改版。** 在 GitHub 的 Releases → `v1.0.0` → Assets 下載 APK 並安裝，在 App 設定 Worker URL、API_TOKEN 及自己的公開 GitHub Repo。需要升級時，修改 `app/build.gradle.kts` 的版本（如 versionCode 2、versionName 1.0.1）、推送提交及相符的 `v1.0.1` Tag，沿用同一套 Secrets 和簽章。舊版 App 就能檢查並下載新版 APK。初版若以不同簽章的 Debug APK 安裝，不能直接覆蓋成正式 Release。

### CI 安全與觸發行為

- 只在 `v*` Tag push 或手動觸發時執行，不包含 PR 自動執行。只有 `refs/tags/v*` 會發布正式 Release。
- Gradle 測試先於還原 Keystore；簽章參數只從 Secrets 注入，Keystore 在 Runner 暫存目錄內還原，並在成功或失敗時清除。工作流程會驗證 APK 簽章，且只上傳 APK，不上傳 Keystore、Gradle 資料或環境變數。
- 不使用含簽章參數的 Gradle 組態快取或 build cache，停用 setup-gradle 的跨工作快取；因此首次建置下載依賴可能較久。
- 公開 Repo 的 Workflow 與 Logs 可見；只執行你信任的分支及 Tag，請限制其他人對 Repo 的寫入權限。不要開啟 shell tracing 或輸出 Secret。
- 工作流程靜態檢查與專案封裝已完成；實際 GitHub Actions 雲端打包需在你建立 Repo、設定 Secrets 後首次執行驗證。

Kotlin / Jetpack Glance / Compose Material 3 / WorkManager / OkHttp / kotlinx.serialization。既有 Cloudflare Worker API 完全不需修改；所有 Mock 數據都是示例，不代表平台實際權益。

## 選用：原本的 Android Studio 本機建置流程（6 步）

1. 安裝 Android Studio（支援 AGP 8.7.3）及 SDK Platform 35、Build Tools 35；Gradle JDK 選 17。解壓縮後以 Android Studio Open 開啟此根目錄，Sync Gradle。已附標準 Gradle 8.9 Wrapper，不需另裝 Gradle。
2. 執行 `./gradlew testDebugUnitTest assembleDebug`（Windows：`gradlew.bat testDebugUnitTest assembleDebug`），用實機或 Emulator Run。預設 Mock；長按桌面新增「AI Quota Monitor Widget」，先 4x2，再拉高至 4x3。實際 cell 尺寸由 Launcher 決定；詳細模式可捲動。App 設定填 Worker 根網址、Token，測試連線並關閉 Mock，儲存。
3. Android Studio → Build → Generate Signed Bundle / APK → APK → 建立/選取自己的 release keystore → release。妥善備份 keystore、密碼（不可上傳 GitHub）。日後所有更新都須保持 applicationId 與同一簽章；以 debug APK 安裝的初版不能直接覆蓋成不同簽章的 release APK。
4. 在 GitHub 建立公開 repository（預設設定顯示 placeholder，請改成實際 owner/repo）。將專案原始碼推送至 Repo；Release 建立 tag `v1.0.0`，填更新說明，附上單一簽署的通用 APK，例如 `ai-quota-universal.apk`，發布為正式 Release（不是 draft/prerelease）。不必上傳 Token 或 keystore。
5. 安裝初版 release APK，App 設定填 GitHub owner/repo。按「檢查更新」；如果發現新版，確認更新說明後選下載並安裝。下載完成回 App 按「安裝 APK」；Android 13+ 可授權通知（拒絕仍可在 App 看進度）。若系統要求允許此來源，依畫面前往設定，返回後由系統安裝器確認。沒有靜默安裝。
6. 後續改版：於 app/build.gradle.kts 將 versionName 改為例如 1.0.1、versionCode 改為 2，使用同一 release keystore 簽署後發布新 tag `v1.0.1` 與通用 APK。測試舊版 App 能下載並升級、保留設定與 Widget。

## 資料及更新行為

- GET Worker /quota 帶 Bearer Token；POST 只帶指定平台 reserve.enabled / reserve.count。Worker 負責 updatedAt。POST 成功回應直接合併；GET 較舊 KV 快照不覆蓋較新時間戳。回寫錯誤不自動重送，需先重新整理。
- Worker URL 僅接受 HTTPS，去除末尾 / 及 /quota，禁止 URL 內帳密、query 和 fragment，避免重複路徑。Worker HTTP redirects 不跟隨。GitHub API 不傳 Worker Token。
- EncryptedSharedPreferences + Android Keystore AES256 保護設定與快取，禁用備份。加密儲存故障不會降級成明文。Mock 與 API 快取分離，變更 Worker URL 或 Token 時清除 API 快取。
- WorkManager 每 30 分鐘嘗試 GET；Android Doze / 省電可能延遲。失敗保留上一份快取，並更新 Widget；手動 Widget 更新交由一次性 WorkManager 執行。App UI 開啟時每秒重算時間；Glance 是 RemoteViews，Widget 的倒數、15 分鐘過期警告只在重繪時重新計算，不是每秒即時更新。到期不會把額度改成 100%。
- 4x2 顯示各平台最嚴重的額度池與備用券；4x3 詳細清單可捲動，顯示所有池與重置時間。Widget 按鈕單獨觸發手動刷新，其餘區域開啟 App。
- 重置券開關關閉時保留 count，僅為手動追蹤，不會真的使用或兌換平台券。
- GitHub latest 用 SemVer 比較（允許 v 前綴與預發布版本排序；build metadata 不影響排序），僅支援公開 Repo 與 GitHub Releases 正式版。若有多個 APK，優先檔名含 universal；否則必須單一 APK。下載在 app 專屬 Download/updates 目錄，用 DownloadManager 管理，程序重啟後可恢復追蹤。
- APK 安裝前驗證 packageName、versionCode、versionName 與 Release tag、簽章與目前 APK 相符；若 GitHub 回傳 sha256 digest 也會比對。只支援相同目前簽署者，不支援簽章輪替。系統安裝器提供最終安裝確認。
- 自用側載，不以 Google Play 發布為前提；若未來刊登 Play，需重新評估 REQUEST_INSTALL_PACKAGES 與自行更新政策。
