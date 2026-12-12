# Linux-ядро Xray

Официальный бинарник Xray-core для Linux x86_64, без пересборки и патчей.

## Источник

- Релиз: https://github.com/XTLS/Xray-core/releases/tag/v26.11.9
- Архив: https://github.com/XTLS/Xray-core/releases/download/v26.11.9/Xray-linux-64.zip
- Версия: Xray-core v26.11.9, Linux x86_64 (ELF64, little-endian)
- Лицензия: MPL-2.0, текст — `LICENSE` (побайтово совпадает с лицензией из архива).

## Контрольные суммы (SHA-256)

| Файл | Размер | SHA-256 |
| --- | ---: | --- |
| Xray-linux-64.zip (скачанный архив) | 16 754 078 | `B651F7E1D9966EE2C1B1EE1BF8B52C72771824D3065DCE96BBC8BCC19ED95F82` |
| core/linux/xray | 35 434 620 | `E87BCE586ACDB9136AA5B1F1D9C8DB9F1EA1D145B6D86368C7F6F662F9F6A66D` |
| core/linux/LICENSE | 16 725 | `1F256ECAD192880510E84AD60474EAB7589218784B9A50BC7CEEE34C2B91F1D5` |

Суммы `geoip.dat`, `geosite.dat`, `LICENSE` и `README.md` из того же архива
совпадают с файлами в `core/common/` — общие ассеты не дублируются.

## Проверка

- Формат: первые байты `7F 45 4C 46` (\x7fELF), class=2 (ELF64), data=1
  (little-endian), version=1, osabi=0 (System V) — корректный Linux x86_64.
- Версия запущена в WSL Ubuntu на этой машине:

  ```
  $ cp /mnt/c/X-BAR-desktop/core/linux/xray /tmp/xbar-xray && chmod +x /tmp/xbar-xray
  $ /tmp/xbar-xray version
  Xray 26.11.9 (Xray, Penetrates Everything.) 676eaf6 (go1.27.3 linux/amd64)
  A unified platform for anti-censorship.
  ```

  На Windows бинарник не запускается (нет ELF-загрузчика); проверка выполнена
  на Linux-ядре WSL, а не эмуляцией.

## Права

В git файл хранится с режимом `100755`; в deb и tar.gz попадает исполняемым.
В Windows-пакет `core/linux/xray` не попадает: `build.gradle.kts` копирует
`core/linux` только в Linux app image.
