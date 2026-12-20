# Asisten JP v2.0 (`id.pulzzstore.asistenjp`)

Aplikasi Android Kotlin + WebView lokal (tanpa izin internet) untuk membantu operasional **jasun / jaspost (JP)** di WhatsApp:
- Membaca layar WhatsApp secara real-time melalui `AccessibilityService`.
- Mencocokkan kata kunci produk murni (Instagram Followers/Likes/Views, TikTok, Saluran WA) dengan skor unik dan kata pengecualian.
- Filter anti-pembeli saat merekam variasi format pesan unik admin ke penyimpanan lokal.
- Kontrol **Floating Overlay** ringkas (**JP**, **Tanya**, **Stop**) untuk layar Oppo A18 (`1612 x 720`).
- Siklus cek cepat default **10 detik**, **cooldown 10 detik** per nomor admin, dan **istirahat otomatis 3 menit setiap 10 menit**.
- Export / Import backup penuh via JSON.

## Cara Build APK dari HP (GitHub Actions)
1. Upload isi ZIP ini ke root repository `pulzz-store/botwa` (misalnya lewat **GitPush ZIP** atau upload langsung ke branch `main`). Pastikan folder `.github/workflows/build-apk.yml`, `settings.gradle.kts`, dan folder `app/` berada langsung di root repo (bukan di dalam subfolder).
2. Buka tab **Actions** di repository GitHub -> pilih workflow **Build Asisten JP APK**.
3. Workflow menggunakan **JDK 17**, **Gradle 8.7** (`gradle/actions/setup-gradle@v4`, tanpa bergantung pada file `gradlew`), **AGP 8.5.2**, **Kotlin 1.9.24**, dan **Android SDK 34** dengan lisensi otomatis.
4. Setelah status berubah hijau, unduh artifact **`AsistenJP-v2-debug-apk`** untuk mendapatkan `app-debug.apk`.
5. Pasang APK di HP, aktifkan **Accessibility Service (Asisten JP)**, izinkan **Overlay (Tampil di atas aplikasi lain)**, dan atur **Bebas Batas Baterai** agar overlay tidak dimatikan sistem.
