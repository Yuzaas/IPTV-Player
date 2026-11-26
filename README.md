# IPTV Player (Android TV)

<p><img src="branding/banner.png" width="480" alt="IPTV Player"> <img src="branding/icon.png" width="120" alt="icon"></p>

Безплатен IPTV плеър за Android TV боксове, с интерфейс в стила на TiviMate. Управлява се изцяло с дистанционно.
Free IPTV player for Android TV boxes with a TiviMate-style, remote-friendly UI. *(English below.)*

> Приложението е **само плеър**: не съдържа и не предоставя канали. Потребителят въвежда собствен M3U линк или Xtream Codes акаунт.

## Функции

- Плейлисти **M3U/M3U8** (URL) и **Xtream Codes API**. Поддържа няколко плейлисти и превключване между тях.
- **EPG (XMLTV)**: `.xml` и `.gz`, няколко източника, разделени със запетая. Взема и `url-tvg` от M3U. Данните се кешират в SQLite.
- Списък с канали над картината: групи, лога, текущо предаване, прогрес.
- **ТВ програма** (EPG решетка), прозорец от 2 часа, навигация назад до 7 дни.
- **Архив (catch-up)**: `default`, `append`, `shift`, `flussonic` и Xtream `timeshift`.
- Любими (дълго OK или бутон MENU), последно гледани, търсене.
- Родителски PIN и заключени групи.
- Директен избор на канал с цифрите на дистанционното, зап с ▲/▼ и CH+/CH−.
- Хардуерно декодиране (Media3/ExoPlayer), HLS и MPEG-TS, автоматично повторно свързване.
- Интерфейс на **български** и **английски**, цветови акценти (основа за бъдещи скинове).
- **Бърз старт**: последният гледан канал тръгва веднага, още преди да се прочете плейлистата. Обновяването на каналите (на всеки 12 ч) и на EPG се пуска във фонов режим, след като картината тръгне.
- **Дневник (лог)** за диагностика: *Настройки → Дневник (лог)*. Записва се и във файл `Android/data/com.yuzaas.iptvplayer/files/logs/app.log`, включително сривовете. Паролите и потребителските имена са скрити.

## Управление (като в TiviMate)

| Бутон | Действие |
|---|---|
| OK | Бързо меню: последни канали, аудио, субтитри, мащаб, от началото |
| Задържане на OK | Бързо меню с фокус върху действията; върху канал: контекстно меню |
| ▲ / ▼, CH+ / CH− | Следващ / предишен канал (може да се обърне в настройките) |
| ◄ | Списък с канали (◄ пак: групи); в архив −30 сек |
| ► | Предишно гледан канал; в архив +30 сек |
| 0–9 | Канал по номер |
| Назад | ТВ програма |
| Задържане на Назад | Обратно на цял екран / главно меню |
| MENU · GUIDE · INFO | Главно меню · ТВ програма · инфо лента |

Обратна връзка: *Настройки → Относно → Докладвай проблем / Предложи подобрение*. Показва QR код с готов имейл (данни за устройството + последните грешки от лога). Адресът се задава в `gradle.properties` → `supportEmail=`.

## Инсталиране

1. Отворете **Actions → Build APK → последното успешно изпълнение → Artifacts** и изтеглете `IPTVPlayer-apk`.
   Ако има tag `v*`, APK-то е и в **Releases**.
2. Инсталирайте го на бокса с Downloader, флашка или `adb install IPTVPlayer-*.apk`.

## Компилиране

Компилира се автоматично в GitHub Actions при всеки push. Локално: Android Studio (JDK 17) или `./gradlew assembleRelease`.

Технологии: Kotlin, Jetpack Compose, Media3 1.5, OkHttp, Coil. Минимална версия: Android 7.0 (API 24).

---

## English

Features: M3U and Xtream Codes playlists, XMLTV EPG (gz, multiple sources), TiviMate-like channel overlay and EPG grid, catch-up (default/append/shift/flussonic/Xtream), favorites, recently watched, search, parental PIN with locked groups, number zapping, Bulgarian/English UI, accent themes.

Download the APK from **Actions → Build APK → Artifacts** (or **Releases** for tagged builds).

## Branding

`branding/` съдържа изходните SVG файлове (`icon.svg`, `banner.svg`). Android ресурсите са в `res/drawable*`, `res/mipmap*`. Шрифт на банера: Poppins (OFL).
