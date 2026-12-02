# Защита лабораторных работ № 7 и № 8

**Вариант 5 — доставка еды.** В архиве папка `project` содержит исходники, папка `demo` — готовый JAR и два внешних файла настроек. `FoodDelivery.bundle` содержит историю Git и ветку `labs-7-8-variant-5`.

## 1. Открыть проект в IntelliJ IDEA

1. Распакуйте ZIP в отдельную папку. В IntelliJ IDEA выберите **File → Open**, укажите папку `project` и откройте её в новом окне.
2. Проверьте SDK. Проект компилируется для Java 17, с установленным JDK 21 он также работает. Дождитесь импорта Maven.
3. Откройте `config/dev.properties`, `config/test.properties`, `ApplicationConfig.java`, `OrderService.java` и `DeliveryDemo.java`. Покажите, что внешний файл читается один раз при запуске, после чего минимум и тариф передаются в сервис через конструктор.
4. Запустите `DeliveryDemo.main()`. Для второго запуска откройте **Run → Edit Configurations**, укажите рабочую папку `project` и задайте **VM options** `-Dapp.config=config/test.properties`. Альтернатива — `APP_ENV=test` в поле **Environment variables**. Режим предыдущих лабораторных с командами `success`, `invalid`, `error`, `exit` и метриками Prometheus запускается из класса `App` или аргументом `--interactive` у JAR.

## 2. ЛР № 7 — конфигурация и расчёт стоимости

Из папки `demo` можно показать результат сразу. Из папки `project` сначала выполните `mvn clean verify` и в командах замените `application.jar` на `target/application.jar`.

```powershell
Get-FileHash .\application.jar -Algorithm SHA256
java '-Dapp.config=config/dev.properties' -jar application.jar --verify dev
java '-Dapp.config=config/test.properties' -jar application.jar --verify test
Get-FileHash .\application.jar -Algorithm SHA256
```

| Окружение | Минимум заказа | Доставка | Результат корзины на 25,00 | Результат корзины ровно на минимуме |
| --- | ---: | ---: | --- | --- |
| `dev` | 20,00 | 3,00 | Принята, итого 28,00 | Принята, итого 23,00 |
| `test` | 35,00 | 7,00 | Отклонена | Принята, итого 42,00 |

Сервис сначала сравнивает сумму блюд с минимумом. Стоимость доставки и скидка участвуют в расчёте итоговой суммы. В обоих окружениях проверяются успешное сохранение, отказ при недоборе 0,01 и отсутствие отклонённого заказа в репозитории. Завершение подтверждает `SMOKE_OK`.

**Изменение без пересборки.** Создайте копию файла и поменяйте только плату за доставку. Для корзины на 25,00 итог изменится с 28,00 до 29,50 при том же SHA-256 JAR.

```powershell
(Get-Content .\config\dev.properties -Raw).Replace('delivery.fee=3.00','delivery.fee=4.50') |
    Set-Content .\config\local.properties -Encoding ascii
java '-Dapp.config=config/local.properties' -jar application.jar --verify dev
Get-FileHash .\application.jar -Algorithm SHA256
```

**Ошибки запуска.** В копиях конфигурации измените указанный параметр и запустите `java '-Dapp.config=config/local.properties' -jar application.jar --check-config`. После каждого запуска в PowerShell выведите `$LASTEXITCODE`. Для отрицательной доставки и текстового минимума ожидается код **2**.

| Ошибка в копии | Что увидеть в журнале |
| --- | --- |
| `delivery.fee=-1.00` | `delivery.fee must be non-negative` |
| `order.minimum.amount=abc` | `order.minimum.amount must be a decimal amount` |
| Нет строки `order.minimum.amount` | `Missing required setting: order.minimum.amount` |
| `app.environment=prod` | `Unsupported environment` |
| Передан путь к отсутствующему файлу | `Cannot read configuration file` |

Три поля обязательны. Минимум строго положительный, доставка может быть нулевой. Суммы хранятся в `BigDecimal`, допустимы до девяти цифр в целой части и до двух после точки. Приоритет выбора файла — `-Dapp.config`, затем `APP_CONFIG`, затем `APP_ENV`. Если ни одного параметра нет, используется `config/dev.properties`. Режим `--check-config` проверяет загрузку, режим `--verify` проверяет ещё и бизнес-операции. Код **3** означает, что проверка бизнес-операции не прошла.

**Промокод.** Локально можно показать только сгенерированное тестовое значение, которое передаётся процессу через переменную окружения. Скидка для корзины на 25,00 составит 2,50, итог с доставкой — 25,50.

```powershell
$env:ADMIN_PROMO_TOKEN = [guid]::NewGuid().ToString('N')
try {
    java '-Dapp.config=config/dev.properties' -jar application.jar --admin-promo dev
} finally {
    Remove-Item Env:ADMIN_PROMO_TOKEN
}
```

Покажите строку `ADMIN_PROMO_APPLIED`, поля `discount` и `total`. В Jenkins та же переменная передаётся из **Secret text** только на время проверки промокода. В Git хранится ID записи `food-delivery-admin-promo`. Для локальных настроек предусмотрены игнорируемые файлы `.env`, `.env.local`, `config/local.properties`, `config/secrets.properties`.

## 3. Подключение к Git и Jenkins

Для работы с историей клонируйте bundle из корня распакованного комплекта в новую папку. Существующий checkout и основную ветку менять не требуется.

```powershell
git clone --branch labs-7-8-variant-5 .\FoodDelivery.bundle .\FoodDelivery-Labs
Set-Location .\FoodDelivery-Labs
git remote set-url origin https://github.com/murakamixx/FoodDelivery.git
git log -2 --oneline
```

Если ветка ещё отсутствует на GitHub, для показа автоматического обновления первым опубликуйте коммит `88fc987` с `revision-1`. Запустите по нему успешную сборку. Затем отправьте HEAD с `revision-2` в ту же ветку. Если версия уже опубликована, выполните показ обновления в отдельной демонстрационной ветке и укажите её в отдельной job.

```powershell
git push origin 88fc987:refs/heads/labs-7-8-variant-5
# После успешного развертывания revision-1
git push -u origin HEAD:refs/heads/labs-7-8-variant-5
```

1. В Jenkins создайте отдельную **Pipeline** job, например `FoodDelivery-Labs7-8`. В **Definition** выберите **Pipeline script from SCM → Git**. Укажите URL из `git remote -v`, ветку `*/labs-7-8-variant-5` и **Script Path** `Jenkinsfile`. Если репозиторий приватный, выберите существующую учётную запись Jenkins для чтения GitHub.
2. Для выбранной job или её папки добавьте **Credentials → Secret text** с ID `food-delivery-admin-promo`. Значение придумайте или сгенерируйте для защиты. Этот секрет относится только к учебному промокоду.
3. Windows-агенту нужны `git`, `mvn` и `powershell.exe`. В Jenkinsfile указан тот же путь к JDK, что в исходном проекте — `C:\Program Files\Java\jdk-21.0.12`. На другом компьютере обновите путь в своей ветке. Учётка агента должна иметь право создать соседний каталог `%WORKSPACE%@deploy`.
4. Если список параметров ещё пуст, выполните **Build Now** после добавления записи Secret text. После загрузки Jenkinsfile появится **Build with Parameters**. Оставьте оба флага ошибок выключенными для обычного запуска.

## 4. ЛР № 8 — развертывание, обновление и откат

Этапы в Console Output идут в следующем порядке. **Checkout → Build → Static Analysis → Test → Package → Configuration Check → Deploy → Run and Verify.** В Checkout виден SHA коммита, а в Package — `target/application.jar`. В Deploy при копировании проверяются контрольные суммы JAR и обеих конфигураций. Smoke-тест запускает уже развернутый JAR и проверяет выбранное окружение, расчёт и отказ.

| Запуск | Параметры | Что показать |
| --- | --- | --- |
| 1 | `dev`, оба флага выключены | Успешные этапы. `CONFIG_OK`, `ADMIN_PROMO_APPLIED`, `DEMO_VERSION revision-1`, `SMOKE_OK environment=dev` |
| 2 | `test` после отправки `revision-2`, оба флага выключены | Другой Git SHA, `BACKUP_OK`, новая SHA-256, `DEMO_VERSION revision-2`, `SMOKE_OK environment=test` |
| 3 | `test`, `FAIL_TEST_DEMO=true` | Один контролируемый отказ JUnit. `Package`, `Deploy` и `Run and Verify` пропущены, SHA развернутого JAR прежняя |
| 4 | `test`, `FAIL_STARTUP_DEMO=true`, флаг ошибки теста выключен | Настройки в копии развертывания отклонены, код Java 2. Сборка Jenkins остаётся **FAILURE**, в журнале появляется `ROLLBACK_OK` |
| 5 | `dev` или `test`, оба флага выключены | Полный успешный прогон после экспериментов |

Чтобы отличить по SHA неудачный кандидат от активной версии, можно отправить в ту же демонстрационную ветку следующий небольшой коммит с изменением `DEMO_REVISION` и запустить для него опыт № 4. Периодический опрос Git в Jenkins запускает сборку с параметрами по умолчанию. Для воспроизводимого опыта со старой версией используйте отдельную job и ветку либо проведите обновление под наблюдением Console Output сразу после push.

Откройте путь после `DEPLOY_OK directory=`. Покажите `application.jar`, `config/dev.properties`, `config/test.properties` и `backup/previous-application.jar`. Скопируйте абсолютный путь каталога в `$deploy`.

```powershell
Get-FileHash (Join-Path $deploy 'application.jar') -Algorithm SHA256
Get-FileHash (Join-Path $deploy 'backup/previous-application.jar') -Algorithm SHA256
java "-Dapp.config=$deploy\config\test.properties" -jar "$deploy\application.jar" --verify test
```

После запуска № 4 SHA активного JAR должна совпасть с SHA ранее успешного развертывания. Файлы обоих окружений также восстанавливаются. При ошибке первого развертывания скрипт убирает файлы кандидата и выводит `ROLLBACK_NO_PREVIOUS`. Снимок создаётся до замены. При ошибке резервирования копирование кандидата не начинается.

## 5. Проверки, выполненные на копии проекта

- JUnit через Maven Surefire — 19 пройденных проверок. С включённым лабораторным флагом Surefire зафиксировал один ожидаемый отказ.
- Checkstyle — 0 нарушений. Maven Shade создал исполняемый JAR. Из-за ограничения Windows на завершение встроенного компилятора классы были подготовлены вызовом `javac`, проверены и упакованы Maven отдельно.
- Один и тот же JAR прошёл два окружения и запуск с изменённой платой 4,50. Ошибочные настройки дали код 2. Фиктивное значение промокода отсутствовало в консоли и журнале приложения.
- Скрипт развертывания обновил `revision-1` до `revision-2`, сохранил резервную копию и после неудачного запуска восстановил предыдущий JAR и обе конфигурации. Восстановленный JAR повторно прошёл `test`. SHA-256 приведены в `demo/verification.txt`.
- Контрольный Jenkinsfile проверен на синтаксис Groovy. Вход в Jenkins и публикация удалённой ветки нужны для подтверждения Console Output, Credentials Binding и пропуска этапов в работающей Jenkins Job.

## Краткие ответы для защиты

- **Configuration Management** — управление настройками и их изменениями. **Окружение** — набор настроек для конкретного запуска. Формат `.properties` хранит пары ключ–значение, которые читает `java.util.Properties`. Внешний файл заменяется без сборки JAR.
- **Переменная окружения** передаёт данные отдельному процессу. **Значение по умолчанию** выбирается, если настройка не задана. Обязательные поля валидируются до бизнес-операций. Журнал называет окружение, проблемное поле или причину отказа.
- **Jenkins Credentials** передаёт секрет шагу из защищённой записи. `.gitignore` предупреждает случайное добавление локального файла, уже записанный в истории секрет он не удаляет.
- **Развертывание** размещает готовый артефакт и настройки в каталоге, отдельном от исходников и сборки. **Исполняемый JAR** содержит точку входа для `java -jar` и в этом проекте включает зависимости. **Deploy** размещает файлы, **Run and Verify** проверяет работу именно размещённой версии.
- **Smoke-тест** проверяет ключевой сценарий после запуска. **Backup** сохраняет предыдущую версию. **Rollback** возвращает её в рабочий каталог при ошибке кандидата. Успешная повторная проверка и совпадение SHA-256 подтверждают восстановление.
