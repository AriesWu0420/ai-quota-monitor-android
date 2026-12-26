# v1.0.0 驗證記錄

- Kotlin 2.0.21 直接編譯所有 12 個 main Kotlin 檔案：通過。使用 Android API 35 android.jar、Jetpack Glance 1.1.1、Compose BOM 對應 1.7.6 / Material3 1.3.1、WorkManager 2.10.0、kotlinx.serialization 1.7.3 和實際 AndroidX 類別庫，使用 Compose 及 serialization compiler plugins；BuildConfig 在直接編譯測試中以相同版本常數暫時提供（正常 Gradle 建置會產生）。
- JUnit：5/5 通過。倒數／過期／警示、reserve-only JSON、舊快取合併、SemVer、URL / Repository 驗證。
- AAPT2：app/src/main/res 資源 compile 通過。XML 與版本目錄 TOML 解析通過。
- EncryptedSharedPreferences / MasterKey 1.1.0 API 有棄用警告；此版仍使用使用者允許的方式，Android Keystore 加密。沒有退回明文。
- Gradle 8.9 Wrapper 已用官方 Gradle 發行版生成，含 jar、Windows / Unix 啟動檔。
- 未完成完整 Gradle assembleDebug：執行環境的 Maven/Google Maven 網路依賴解析花費過長；直接 Kotlin 編譯不是 APK 打包的替代驗證。
- 未在 Android 實機／模擬器測試 Widget 渲染、系統安裝器、實際 Worker / GitHub 連線；未提供已簽章 APK。請於 Android Studio 執行完整 assembleDebug 與真機測試。
