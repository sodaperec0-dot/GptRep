# Безопасность ReMesh

[Сообщите об уязвимости приватно через GitHub Security](https://github.com/sodaperec0-dot/GptRep/security/advisories/new). Укажите версию ReMesh, затронутый раздел, шаги воспроизведения и возможные последствия. Используйте собственные тестовые данные и удаляйте из примеров пароли, ключи и данные учеников. Обсуждение исправления ведётся в приватном отчёте.

Исправления безопасности выпускаются для актуальной стабильной версии. Обновления скачивайте со [страницы релизов ReMesh](https://github.com/sodaperec0-dot/GptRep/releases).

## Проверка APK

Скачайте APK, SHA256SUMS.txt и remesh-sbom.cdx.json из одного релиза, где доступны все три файла. Из этой папки выполните команды.

~~~sh
sha256sum -c SHA256SUMS.txt
apksigner verify --verbose --print-certs mesh-expressive.apk
gh attestation verify mesh-expressive.apk --repo sodaperec0-dot/GptRep --signer-workflow sodaperec0-dot/GptRep/.github/workflows/android-release.yml
~~~

В PowerShell SHA-256 можно получить через Get-FileHash .\mesh-expressive.apk -Algorithm SHA256. Сравните результат со строкой для APK в SHA256SUMS.txt. Отпечаток сертификата из apksigner должен совпасть с эталоном.

~~~text
8f546c700e3de39c48d1862d931f62c8ec989b301a93dbf3a2e3bf303956877a
~~~

SBOM перечисляет зависимости, разрешённые Gradle для релизного APK. Для старых выпусков без дополнительных файлов используйте apksigner и тот же отпечаток.
