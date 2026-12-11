# Polski B1

Тренажёр к государственному экзамену по польскому языку уровня B1 на арканах 2021–2024 годов
(certyfikatpolski.pl): аудирование, чтение, грамматика с проверкой по официальным ключам и устная часть.

- `index.html` — всё приложение, без сборки; данные в `data/exams.json`, картинки заданий в `img/`.
- Записи аудирования играют прямо с certyfikatpolski.pl (`audioUrl` в данных).
- Прогресс хранится в браузере (localStorage).
- Деплой: Render Static Site из этого репозитория (`render.yaml`).
- `android/` — обёртка WebView; `android/build.sh` собирает APK (MP3 берутся из `~/Downloads`, `--lite` — без них).

Локально: `python3 -m http.server` в этой папке и открыть http://localhost:8000.
