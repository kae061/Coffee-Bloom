# Coffee Bloom

Нативное Android-приложение для курсового проекта о предзаказе в кофейне. Написано на Kotlin и Jetpack Compose. Интерфейс на русском, цены в сомах, время кофейни по Бишкеку.

Выбран Kotlin-трек. Compose отвечает за экраны и навигацию, а Jetpack даёт нативное хранение, фоновые задачи и управление состоянием при смене конфигурации Android. Основной сценарий можно показать без подключения к серверу.

## Скриншоты

| Светлая тема | Тёмная тема |
|---|---|
| <img src="docs/screenshots/coffee-bloom-light.png" width="280" alt="Главный экран Coffee Bloom в светлой теме"> | <img src="docs/screenshots/coffee-bloom-dark.png" width="280" alt="Главный экран Coffee Bloom в тёмной теме"> |

Кадры сняты с главного экрана приложения в Robolectric.

## Запуск

1. Откройте корневую папку проекта в Android Studio.
2. Для Gradle выберите встроенный JDK Android Studio (17 или новее). Для проекта нужен Android SDK API 36.
3. Выберите устройство с Android 8.0 или новее и нажмите **Run** для модуля **app**.

Команда для сборки отладочного APK в PowerShell из корня проекта:

```powershell
.\gradlew.bat :app:assembleDebug
```

Файл после сборки появится в `app/build/outputs/apk/debug/app-debug.apk`.

## Демонстрация

- Войдите с номером, например `555 123 456`, и кодом `123456`. Приложение покажет номер с кодом страны. Имя можно сохранить в профиле.
- Выберите напиток, настройте объём, молоко, сироп и сахар. В корзине можно изменить количество. При оформлении выберите точное время на сегодня или завтра и способ оплаты. Демо-карту можно добавить в профиле или при оформлении.
- В разделе «Заказы» видно время, статус и таймер. После готовности самовывоза появляется QR. Для демонстрации можно нажать «Смоделировать готовность». Кнопка подтверждения получения завершает локальный заказ и начисляет бонусы. Из истории можно повторить заказ и оставить демо-чаевые.
- В разделе «Столики» выберите время и свободный стол на плане зала. Для дозаказа к столу можно сфотографировать его QR или ввести `BLOOM-TABLE:1` вручную. Пример QR доступен в том же разделе.
- В Coffee Bloom Club можно использовать бонусы и купить демо-абонемент на пять чашек. Подарите чашку другому номеру, скопируйте код через меню «Поделиться», войдите под номером получателя на том же устройстве и активируйте код.

## Данные

Меню и история заказов хранятся в SQLite через Room. Таблицы `drinks`, `orders` и `order_lines` связаны внешними ключами; дополнительные данные профилей сохраняются транзакционно в `app_state`. При первом запуске меню заполняется встроенным каталогом. Старое JSON-сохранение импортируется без удаления исходной резервной копии. После загрузки интерфейс читает каталог из базы; REST-обновление меняет её содержимое, а Room Flow обновляет витрину. При недоступности API сохранённое меню остаётся доступным. Для позиций с HTTPS-адресом `image_url` Coil загружает фотографию. При ошибке и в офлайн-режиме приложение использует встроенное фото, а для позиции без фото показывает заглушку.

В профиле откройте **Настройки**: светлая, тёмная и системная тема, адрес API, ручное обновление меню, фоновое обновление в нетарифицируемой сети и уведомления. WorkManager выполняет синхронизацию примерно каждые 6 часов; утреннее напоминание ориентировано на 09:00 по Бишкеку, но Android может отложить его. Уведомления включаются пользователем с запросом разрешения Android 13+.

Поиск использует задержку 350 мс и обращается к `/v1/menu?q=…`, если настроен сервер. При ошибке связи запрос выполняется по локальному каталогу. Во время ввода предыдущие результаты остаются на экране. При ширине от 720 dp основной каталог показывает три колонки. В напитках доступны S/M/L; M находится между базовым и большим объёмом и стоит на 20 сом дороже базового, L — на 40 сом. Калории показываются только при наличии значения в API; неизвестные значения не подменяются выдуманными числами. В деталях локального заказа до готовности можно изменить количество, размер, молоко, сироп и комментарий. Заказы со списанными бонусами не редактируются, чтобы не нарушать расчёт баланса. Историческая цена сохраняется; повтор заказа использует актуальные цены меню.

Оплата, подтверждение телефона, готовность локальных заказов и выдача работают в демонстрационном режиме. Напоминание о локальном заказе сообщает о наступлении выбранного времени, а не о фактической готовности напитка. Для работы в кофейне нужны настроенные серверные интеграции и подтверждение бариста.

## Используемые API

- **Coffee Bloom FastAPI** обслуживает каталог, серверный поиск, данные об удобствах, интервалы выдачи и серверные заказы. Адрес сохраняется в настройках. [Запуск и API](backend/README.md)
- **Open-Meteo** возвращает температуру в Бишкеке для рекомендации напитка. [Документация Open-Meteo](https://open-meteo.com/en/docs)
- **OpenFreeMap** поставляет карту через MapLibre. Каталог кофеен и часы работы загружаются из локального снимка данных OpenStreetMap. [OpenFreeMap](https://openfreemap.org/)

## Соответствие требованиям Kotlin-трека

| № | Требование | Реализация | Файлы |
|---|---|---|---|
| 1 | Список, детали и формы | Меню, настройка напитка, корзина, оформление и вход | [MenuScreens.kt](app/src/main/java/kg/coffeebloom/app/ui/MenuScreens.kt) · [AltCustomizerScreen.kt](app/src/main/java/kg/coffeebloom/app/ui/AltCustomizerScreen.kt) · [AltAccountScreens.kt](app/src/main/java/kg/coffeebloom/app/ui/AltAccountScreens.kt) |
| 2 | Ленивый список из базы и изображения | Каталог из Room Flow, LazyColumn, Coil с локальной фотографией | [AltDesignScreens.kt](app/src/main/java/kg/coffeebloom/app/ui/AltDesignScreens.kt) · [BloomDatabase.kt](app/src/main/java/kg/coffeebloom/app/BloomDatabase.kt) · [BloomUi.kt](app/src/main/java/kg/coffeebloom/app/ui/BloomUi.kt) |
| 3 | Material 3 | Светлая, тёмная и системная темы | [MainActivity.kt](app/src/main/java/kg/coffeebloom/app/MainActivity.kt) · [AltDesignSystem.kt](app/src/main/java/kg/coffeebloom/app/ui/AltDesignSystem.kt) · [BloomSettingsScreen.kt](app/src/main/java/kg/coffeebloom/app/ui/BloomSettingsScreen.kt) |
| 4 | Структура проекта | Данные, UI, DI и фоновые задачи лежат в отдельных пакетах | [data/](app/src/main/java/kg/coffeebloom/app/data) · [ui/](app/src/main/java/kg/coffeebloom/app/ui) · [di/](app/src/main/java/kg/coffeebloom/app/di) · [worker/](app/src/main/java/kg/coffeebloom/app/worker) |
| 5 | Проверки | Unit, миграция Room, Compose UI и Android Lint | [BloomViewModelTest.kt](app/src/test/java/kg/coffeebloom/app/BloomViewModelTest.kt) · [DatabaseMigrationTest.kt](app/src/test/java/kg/coffeebloom/app/DatabaseMigrationTest.kt) · [DrinkFlowTest.kt](app/src/test/java/kg/coffeebloom/app/DrinkFlowTest.kt) |
| 6 | Жизненный цикл | Обновление меню на ON_RESUME, сохранение экранного состояния | [BloomNavigation.kt](app/src/main/java/kg/coffeebloom/app/ui/BloomNavigation.kt) · [BloomViewModel.kt](app/src/main/java/kg/coffeebloom/app/ui/BloomViewModel.kt) |
| 7 | State holder | Hilt ViewModel отдаёт StateFlow, Compose читает его с учётом жизненного цикла | [BloomViewModel.kt](app/src/main/java/kg/coffeebloom/app/ui/BloomViewModel.kt) · [MainActivity.kt](app/src/main/java/kg/coffeebloom/app/MainActivity.kt) |
| 8 | Navigation Compose | NavHost, вкладки с saveState/restoreState, product/{productId} и order/{orderId} | [BloomNavigation.kt](app/src/main/java/kg/coffeebloom/app/ui/BloomNavigation.kt) |
| 9 | Состояния интерфейса | Загрузка, ошибка с повтором, пустое меню и данные | [BloomViewModel.kt](app/src/main/java/kg/coffeebloom/app/ui/BloomViewModel.kt) · [BloomNavigation.kt](app/src/main/java/kg/coffeebloom/app/ui/BloomNavigation.kt) |
| 10 | Retrofit и типизированный JSON | Меню, поиск, погода, интервалы выдачи и данные о кофейнях | [CatalogApi.kt](app/src/main/java/kg/coffeebloom/app/data/CatalogApi.kt) · [LocalServices.kt](app/src/main/java/kg/coffeebloom/app/data/LocalServices.kt) |
| 11 | Репозитории и Hilt | Общий граф зависимостей для экрана, виджета и воркеров | [BloomRepository.kt](app/src/main/java/kg/coffeebloom/app/data/BloomRepository.kt) · [AppModule.kt](app/src/main/java/kg/coffeebloom/app/di/AppModule.kt) · [BloomApplication.kt](app/src/main/java/kg/coffeebloom/app/BloomApplication.kt) |
| 12 | Room и DataStore | 4 таблицы, миграции 1→2→3, Flow меню и заказов, настройки и история поиска | [BloomDatabase.kt](app/src/main/java/kg/coffeebloom/app/BloomDatabase.kt) · [BloomPreferences.kt](app/src/main/java/kg/coffeebloom/app/data/BloomPreferences.kt) |
| 13 | WorkManager и уведомления | Синхронизация по сети без тарификации и напоминания с разрешением Android 13+ | [BloomBackground.kt](app/src/main/java/kg/coffeebloom/app/worker/BloomBackground.kt) · [BloomSettingsScreen.kt](app/src/main/java/kg/coffeebloom/app/ui/BloomSettingsScreen.kt) · [AndroidManifest.xml](app/src/main/AndroidManifest.xml) |

## Проверки

Нативные unit-, Room migration- и Compose UI-тесты:

```powershell
.\gradlew.bat test lint
```

Если тестовый JVM-процесс Windows не находит классы из-за кириллицы в пути, используйте отдельную папку сборки с латинским путём:

```powershell
$bloomTestBuild = Join-Path $env:TEMP "coffee-bloom-android"
.\gradlew.bat test lint "-PbloomBuildDir=$bloomTestBuild"
```

При использовании заранее загруженного Android JAR для Robolectric добавьте `-PbloomRobolectricSdk=путь_к_папке`. Перед использованием файла сверьте его SHA-512 с артефактом Maven Central; этот параметр отключает сетевую загрузку тестового Android-образа.

Проверки серверного поиска, цен, добавок и идемпотентности.

```powershell
uv run --project backend python -m unittest discover -s backend -p 'test_*.py' -v
```

## Серверный пилот

В корзине Android кнопка «Заказать в кофейне» открывает серверный самовывоз. Приложение и веб-страница гостя используют общую очередь с панелью бариста. Там же есть общая корзина по ссылке, промоподарки и подтверждение удобств на карте. Интеграции SMS, пушей, Wallet, ссылок и тестовой оплаты включаются настройками. [Запуск и контракт API](backend/README.md) · [Конкуренты, идеи и 10 API](docs/designs/coffee-bloom-product-research.md)
