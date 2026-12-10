# AstroResize

[English](README.md)

Модуль LSPosed для шторки управления и экрана блокировки ColorOS.

[Скачать APK](https://t.me/ASTRO_CreationOfMods)

## Возможности

- Перемещение и изменение размеров плиток через режим редактирования шторки.
- Виджеты экрана блокировки с фото, коллажами, текстом, календарём и ярлыками приложений.
- Экспорт багрепорта и отдельного архива системных APK из настроек AstroResize.

## Установка

1. Установите AstroResize на устройство с ColorOS, root-доступом и поддержкой libxposed API 102 в LSPosed.
2. В LSPosed включите AstroResize для **Системного интерфейса** (`com.android.systemui`) и **Обоев и стиля** (`com.oplus.wallpapers`).
3. Перезапустите эти процессы или перезагрузите устройство. Откройте AstroResize и включите изменение размеров плиток или настройте виджеты экрана блокировки.

Совместимость зависит от сборки прошивки.

## Сборка

Понадобятся JDK 17 и Android SDK Platform 37.

```sh
./gradlew :app:assembleDebug
```

В Windows используйте `gradlew.bat`. APK появится в `app/build/outputs/apk/debug/`.

## Ошибки

Укажите модель устройства, сборку прошивки, версию AstroResize и шаги воспроизведения. Если возможно, приложите багрепорт из настроек AstroResize. [GitHub Issues](https://t.me/ASTRO_CreationOfMods)
