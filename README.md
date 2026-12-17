# Шашлык на Абая

Этап 2. Локальный каталог SQLite без начальных блюд. Корзина и заказы пока пусты. Выбор языка сохраняется в профиле. Конфигурация заведения в lib/venue.dart. [План](ROADMAP.md) и [ТЗ](SPEC.md).

## APK через GitHub

Actions → Android APK → Run workflow → main. Сборка также стартует при push в main или work. После успешного запуска скачать архив Shashlyk-Abaya из Artifacts и распаковать app-release.apk.

Демонстрационная сборка подписана отладочным ключом. Ключ на разных машинах может различаться. Если Android отклоняет обновление, удаление старой версии удалит и её локальные данные.

## Локальная сборка

Flutter 3.35.7 stable, JDK 17, Android SDK 36. Проверить окружение через flutter doctor -v. Из корня проекта выполнить

```sh
flutter pub get
flutter gen-l10n
flutter analyze
flutter test
flutter build apk --release
```

Результат в build/app/outputs/flutter-apk/app-release.apk. Для установки на подключённый телефон с включённой отладкой по USB выполнить adb install -r build/app/outputs/flutter-apk/app-release.apk.
