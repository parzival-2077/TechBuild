# Основные сторонние компоненты

Версии закреплены в Gradle и Dockerfile. Транзитивные зависимости устанавливаются из официальных Maven/npm-репозиториев. При выпуске собранного дистрибутива необходимо сохранить LICENSE/NOTICE из соответствующих артефактов; эта таблица не заменяет тексты лицензий.

| Компонент | Версия | Назначение | Лицензия / официальный источник |
| --- | --- | --- | --- |
| Kotlin | 2.2.20 | Язык, JVM/WASM, сериализация | [Apache 2.0](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt) |
| Compose Multiplatform | 1.9.1 | UI, Material 3 | [Apache 2.0](https://github.com/JetBrains/compose-multiplatform/blob/master/LICENSE.txt) |
| Ktor | 3.3.1 | Сервер и HTTP-клиент | [Apache 2.0](https://github.com/ktorio/ktor/blob/main/LICENSE) |
| kotlinx.serialization | 1.9.0 | JSON DTO | [Apache 2.0](https://github.com/Kotlin/kotlinx.serialization/blob/master/LICENSE.txt) |
| Exposed | 0.61.0 | Типизированный SQL DSL/ORM | [Apache 2.0](https://github.com/JetBrains/Exposed/blob/main/LICENSE.txt) |
| PostgreSQL JDBC | 42.7.7 | Драйвер | [BSD 2-Clause](https://github.com/pgjdbc/pgjdbc/blob/master/LICENSE) |
| HikariCP | 6.3.0 | Пул соединений | [Apache 2.0](https://github.com/brettwooldridge/HikariCP/blob/dev/LICENSE) |
| Flyway core/PostgreSQL | 11.7.2 | Миграции | [Apache 2.0 для открытого кода](https://github.com/flyway/flyway/blob/main/LICENSE.txt) |
| jBCrypt | 0.4 | Хеширование паролей | [ISC/BSD](https://www.mindrot.org/projects/jBCrypt/) |
| Apache PDFBox | 3.0.5 | PDF | [Apache 2.0](https://pdfbox.apache.org/license.html) |
| Logback | 1.5.18 | Логирование | [Двойная EPL/LGPL](https://logback.qos.ch/license.html); точную редакцию брать из артефакта версии |
| Coil | 3.3.0 | Загрузка изображений | [Apache 2.0](https://github.com/coil-kt/coil/blob/main/LICENSE.txt) |
| JUnit Jupiter | 5.10.1 | Тесты | [EPL 2.0](https://junit.org/junit5/) |
| PostgreSQL | 16-alpine | СУБД | [PostgreSQL License](https://www.postgresql.org/about/licence/) |
| Nginx | 1.28-alpine | Статика и reverse proxy | [BSD-подобная лицензия](https://nginx.org/LICENSE) |
| DejaVu Sans | Пакет базового образа | Кириллица PDF | [Лицензии семейства DejaVu](https://dejavu-fonts.github.io/License.html) |

Gradle Wrapper использует Gradle 8.13. Полный список разрешённых транзитивных зависимостей после доступной сетевой сборки: `./gradlew :backend:dependencies` и `./gradlew :frontend:dependencies`. Текущий отчёт не содержит SBOM собранных контейнеров, так как контейнеры здесь не были собраны.

Исходный пользовательский каталог и изображения на внешних адресах не входят в лицензии программных библиотек. Сведения об источнике сохранены в catalog/SOURCE_DATA.md.
