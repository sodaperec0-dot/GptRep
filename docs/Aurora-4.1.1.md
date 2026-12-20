# ReMesh 4.1.1 · Aurora Liquid Glass и Mod SDK v4

База — полный архив ветки `remesh-aurora-glass`. Порядок в аудите отражает приоритет по коду. Доля каждого эффекта в длительности кадра требует трассы с устройства.

## Пять источников нагрузки в исходной версии

| Приоритет | Место | Что расходовало время |
|---|---|---|
| 1 | [ModSkinEngine.kt](../app/src/main/java/ru/mesh/expressive/ui/components/ModSkinEngine.kt) · `ModHtmlBackdropLayer`, `ModHtmlOverlayLayer` и [ReMeshModRuntime.kt](../app/src/main/java/ru/mesh/expressive/ui/components/ReMeshModRuntime.kt) · `ReMeshModWebSandbox` | В Cyber HUD фон, рамка и карточка могли одновременно держать три WebView. При раскрытии появлялся ещё один. |
| 2 | [ReMeshModRuntime.kt](../app/src/main/java/ru/mesh/expressive/ui/components/ReMeshModRuntime.kt) · `BindModWebViewLifecycle` и [MainActivity.kt](../app/src/main/java/ru/mesh/expressive/MainActivity.kt) | Жизненный цикл Activity сам по себе не отражает перекрытие карточки, перелистывание, скролл и активную игру. Фоновый декор продолжал конкурировать за кадр. |
| 3 | [script.js](../mods_unpacked/gaming-cyber-hud/script.js) · `aimLoop`, `snakeLoop` и `matrixBgCanvas` | При разблокированной матрице её кадры накладывались на игру. Повторялись рисование сетки и записи в DOM. Непрозрачный игровой Canvas и предел DPR 1,5 уже были в исходнике. |
| 4 | [ReMeshModEngine.kt](../app/src/main/java/ru/mesh/expressive/ui/components/ReMeshModEngine.kt) · `applyModShaderOverlay` и [ModSkinEngine.kt](../app/src/main/java/ru/mesh/expressive/ui/components/ModSkinEngine.kt) · `applyComponentModAgsl` | Создание эффекта внутри блока слоя могло повторяться при неизменных параметрах. Второй путь актуален для сторонних модов. Эти два манифеста не задают компонентные AGSL-эффекты. |
| 5 | [ModDecorEngine.kt](../app/src/main/java/ru/mesh/expressive/ui/components/ModDecorEngine.kt) · `ModScreenDecorOverlay` и [AuroraGlassLight.kt](../app/src/main/java/ru/mesh/expressive/ui/components/AuroraGlassLight.kt) · `auroraBackdropSource` | Мерцание гирлянды заставляло заново рисовать неподвижный иней. Движение стекла добавляло работу во время взаимодействия. Зимняя аврора уже была нативной. |

## Пять проблем интерфейса

| Приоритет | Место | Проблема |
|---|---|---|
| 1 | [HomeReadability.kt](../app/src/main/java/ru/mesh/expressive/ui/screens/HomeReadability.kt) · `guaranteedGlassAlpha` | Проверка крайних фонов могла принять слишком прозрачную карточку, если текст и фон менялись местами по яркости. На промежуточном сером текст исчезал. |
| 2 | [MeshRedesignComponents.kt](../app/src/main/java/ru/mesh/expressive/ui/screens/MeshRedesignComponents.kt) · `MeshDailyHero` и [HomeAgenda.kt](../app/src/main/java/ru/mesh/expressive/ui/screens/HomeAgenda.kt) | Ограничения строк обрезали длинное название и подписи при увеличении системного шрифта. |
| 3 | [Cyber HUD](../mods_unpacked/gaming-cyber-hud/style.css) · профиль и игровые панели | Общий минимум 330 CSS-пикселей занимал лишнее место в профиле. Узкая сетка оставляла мало пространства полю и кнопкам. |
| 4 | [Cyber HUD](../mods_unpacked/gaming-cyber-hud/script.js) · управление Змейкой и [ReMeshModRuntime.kt](../app/src/main/java/ru/mesh/expressive/ui/components/ReMeshModRuntime.kt) · `ReMeshModDashboardCard` | У маленьких кнопок направления было мало места для пальца. Вертикальный свайп мог перейти в прокрутку ленты. |
| 5 | [Winter Frost](../mods_unpacked/winter-frost/index.html) и [ModDecorEngine.kt](../app/src/main/java/ru/mesh/expressive/ui/components/ModDecorEngine.kt) | Свечение виджета, иней и шапки на мелких элементах отвлекали от показаний счётчика и названий. |

## Порядок внедрения

1. Объединить сигналы видимости, приостановить скрытые слои и сохранить текущий раунд при раскрытии.
2. Перенести декор Cyber HUD в Compose, разделить статичные и движущиеся части обоих модов, кэшировать эффекты.
3. Разгрузить игровой цикл, настроить жесты и адаптивную высоту карточек.
4. Проверить читаемость, выровнять отступы шести экранов и убрать повторяющиеся вычисления.
5. Проверить импорт, секреты, паузы, тесты и сборку. На целевом устройстве сравнить времена кадров с исходной версией.

## Что изменено и что это даёт

| Файлы | Изменение и результат |
|---|---|
| [MainActivity](../app/src/main/java/ru/mesh/expressive/MainActivity.kt), [ModRenderPolicy](../app/src/main/java/ru/mesh/expressive/ui/components/ModRenderPolicy.kt) | Общая политика учитывает фокус, активную страницу, перекрытие, касания, раунд и прокрутку. После прокрутки есть задержка 160 мс, чтобы не запускать фон между событиями. |
| [ReMeshModRuntime](../app/src/main/java/ru/mesh/expressive/ui/components/ReMeshModRuntime.kt), [ModSkinEngine](../app/src/main/java/ru/mesh/expressive/ui/components/ModSkinEngine.kt) | `onPause`, `onResume` и событие `remesh:visibility` синхронизируют WebView и JS. При раскрытии выбранный экземпляр переносится в диалог, остальные скрытые WebView под ним освобождаются. У игры нет второй копии. Сторонний HTML может обрабатывать тот же сигнал. |
| [NativeCyberLayer](../app/src/main/java/ru/mesh/expressive/ui/components/NativeCyberLayer.kt), [фон](../mods_unpacked/gaming-cyber-hud/backdrop.html), [рамка](../mods_unpacked/gaming-cyber-hud/overlay.html) | Сетка, свечение и HUD рисуются нативно. В обычной конфигурации с одной карточкой Cyber HUD остаётся один WebView вместо трёх. У статичной геометрии есть кэш. Кометы и телеметрия обновляются примерно 20 раз в секунду в покое и замирают при нагрузке. HTML сохранён для прежних клиентов. |
| [ReMeshModEngine](../app/src/main/java/ru/mesh/expressive/ui/components/ReMeshModEngine.kt), [ModSkinEngine](../app/src/main/java/ru/mesh/expressive/ui/components/ModSkinEngine.kt), [ModDecorEngine](../app/src/main/java/ru/mesh/expressive/ui/components/ModDecorEngine.kt) | Кэш эффекта привязан к шейдеру, размеру и интенсивности. Меньше повторных созданий RenderEffect. Гирлянда вынесена в отдельный слой, поэтому мерцание не перерисовывает веточки. Шапки появляются от 220 × 88 dp. |
| [MeshCard](../app/src/main/java/ru/mesh/expressive/ui/components/MeshCard.kt), [AuroraGlassLight](../app/src/main/java/ru/mesh/expressive/ui/components/AuroraGlassLight.kt) | На непрозрачных карточках отключена лишняя реакция стекла. На время взаимодействия приостанавливается часть оптических эффектов. Ослабленный блик меньше мешает чтению. |
| [HomeReadability](../app/src/main/java/ru/mesh/expressive/ui/screens/HomeReadability.kt), [HomeAgenda](../app/src/main/java/ru/mesh/expressive/ui/screens/HomeAgenda.kt), [MeshRedesignComponents](../app/src/main/java/ru/mesh/expressive/ui/screens/MeshRedesignComponents.kt) | Для урока и таймера выбираются читаемые цвета и достаточная плотность подложки. Длинное название и кабинет могут переноситься. |
| [Главная](../app/src/main/java/ru/mesh/expressive/ui/screens/DashboardScreen.kt), [Уроки](../app/src/main/java/ru/mesh/expressive/ui/screens/ScheduleScreen.kt), [Задания](../app/src/main/java/ru/mesh/expressive/ui/screens/HomeworkScreen.kt), [Оценки](../app/src/main/java/ru/mesh/expressive/ui/screens/MarksScreen.kt) | Сохранены ключи анимаций и вычисления выбранной даты, сокращены промежуточные коллекции. Меньше временных объектов при обновлениях списков. |
| [Настройки](../app/src/main/java/ru/mesh/expressive/ui/screens/SettingsScreen.kt), [Моды](../app/src/main/java/ru/mesh/expressive/ui/screens/ReMeshModsScreen.kt) и четыре основных экрана | Общий интервал между секциями учитывает выбранную плотность интерфейса. Выравнивание карточек согласовано по краям. Стабильные ключи и типы элементов помогают Compose переиспользовать элементы списка модов. |
| [Логика Cyber HUD](../mods_unpacked/gaming-cyber-hud/script.js) | Игровые циклы ограничены 60 кадрами/с. Сетка кэшируется, матрица останавливается в Аркаде, таймер меняет текст при смене десятых, полоса использует transform. Меньше перерисовок и операций разметки. |
| [Стили Cyber HUD](../mods_unpacked/gaming-cyber-hud/style.css), [манифест](../mods_unpacked/gaming-cyber-hud/manifest.json) | Высота зависит от вкладки. На узкой карточке крестовина расположена под полем, кнопки реагируют на pointerdown. Во время игры касания удерживаются внутри виджета. |
| [Winter Frost](../mods_unpacked/winter-frost/index.html), [манифест](../mods_unpacked/winter-frost/manifest.json) | Упрощено свечение, увеличены кнопки, высота округляется вверх. Снег повторно использует частицы и останавливается при скрытии. |
| [HomeReadabilityTest](../app/src/test/java/ru/mesh/expressive/ui/screens/HomeReadabilityTest.kt), [OfficialModPackagesTest](../app/src/test/java/ru/mesh/expressive/data/model/OfficialModPackagesTest.kt) | Два теста читаемости и один тест импорта защищают расчёт контраста, выбор нативного декора и состав настроек. |

## Установка и проверка

Для новой рабочей копии распакуйте полный ZIP. Для обновления чистой 4.1.1 распакуйте ZIP изменений в корень проекта с заменой одноимённых файлов. В обоих вариантах готовые пакеты находятся в `mods/`, а их исходники в `mods_unpacked/`. Для уже импортированных модов выберите обновлённые пакеты в разделе «Моды». Нативный декор и управление жизненным циклом требуют обновлённого приложения.

- `./gradlew :app:testDebugUnitTest :app:assembleDebug` прошёл с JDK 21. Всего 278 тестов в 57 наборах, без падений и пропусков.
- Штатный парсер загрузил оба пакета. Объекты `settingsItems` сверены с исходными архивами, по пять настроек на мод. Версии Cyber HUD 2.0.3 и Winter Frost 1.3.2.
- В мобильном Chromium с имитацией Android-моста проверены ширины 280, 304, 322, 360 и 410 CSS-пикселей при DPR 3. У карточек нет горизонтального переполнения. При ширине 304 профиль занял около 299 px, зимний счётчик 210 px. Высота игры увеличивается, чтобы сохранить размер поля и кнопок.
- В тестовом окружении Chromium проверены пауза и возобновление циклов обеих игр и снега, ввод крестовиной и разблокировка 5 + 2 секретов. Для проверки отдельных условий использовались управляемое время и координаты целей. Эти инструменты не входят в моды.

## Что ещё проверить на устройстве

Частота экрана, нагрузка GPU и конкретная версия Android System WebView влияют на результат. Значения 60 и 120 FPS остаются целями. Контраст на 256 оттенках серого и тест с неудачной палитрой проверяют расчёт цвета. Реальный композитинг стекла поверх фотографии требует визуальной проверки.

1. Сравнить исходную и обновлённую сборки на одном устройстве в одинаковом тепловом режиме. Для каждой повторить прокрутку, Кибер-Аим и Змейку без модов там, где это применимо, с каждым модом и с обоими. Записать Perfetto FrameTimeline, долю пропущенных кадров и p95/p99 времени кадра. Бюджет кадра при 60 Гц — 16,67 мс, при 120 Гц — 8,33 мс.
2. Во время раунда раскрыть карточку, свернуть приложение, вернуться и закрыть диалог. Проверить счёт, звук, продолжение игры, свайпы и восстановление ленты. Проверить WebView через инспектор на debug-сборке.
3. На ширине 360 dp проверить обе темы при масштабе шрифта 100%, 130% и 200% с длинным названием урока, кабинетом, обратным отсчётом, белыми, чёрными и пёстрыми обоями.
