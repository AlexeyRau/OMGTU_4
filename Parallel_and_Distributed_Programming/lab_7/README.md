# Лабораторная работа 7. Поисковый робот на базе Apache Hadoop Map-Reduce

Программа строит обратный индекс наследования Java-классов: для каждого класса или
интерфейса печатает всех его прямых потомков. Используется локальный режим Hadoop,
кластер не требуется.

## Как устроено

- `InheritanceMapper` читает исходный файл целиком, удаляет комментарии и generic-параметры,
  после чего регулярным выражением находит объявления `class` и `interface`.
  Для каждого предка в индекс отправляется пара `родитель -> потомок`.
- `InheritanceReducer` группирует потомков по родителю, убирает дубликаты и сортирует имена.
- `WholeFileInputFormat` подаёт в mapper файл целиком, поэтому корректно обрабатываются
  объявления, разнесённые на несколько строк (как в `lab_2/test_project`).
- Каталог обходится рекурсивно, обрабатываются только файлы `.java`; поддерживаются
  `extends`, `implements` и `permits`.

## Сборка

Нужны JDK 17+ и Maven 3.9+.

```bash
cd lab_7
mvn clean package
```

## Запуск

```bash
java -jar target/inheritance-index-hadoop-1.0.0.jar ../lab_2/test_project
```

Вторым аргументом можно указать каталог для результата Hadoop:

```bash
java -jar target/inheritance-index-hadoop-1.0.0.jar ../lab_2/test_project hadoop-output
```

Через установленный Hadoop:

```bash
hadoop jar target/inheritance-index-hadoop-1.0.0.jar InheritanceIndexHadoop ../lab_2/test_project
```

Пример вывода:

```text
Base <- AbstractThing, AnotherChild, Both, BoundedBox, Container, FinalThing, FromSubfolder, MultiLine, OnlyExtends, StaticNested
Flyable <- Both, Duck, FromSubfolder, Inner, ManyInterfaces, MultiLine, OnlyImplements
Swimmable <- Duck, ManyInterfaces, MultiLine
Всего родителей: 8
Всего детей: 25
```

На новых версиях JDK Hadoop выводит предупреждения о `sun.misc.Unsafe` и native-доступе.
Они не мешают работе; при желании их можно скрыть флагами:

```bash
java --enable-native-access=ALL-UNNAMED --sun-misc-unsafe-memory-access=allow \
     -jar target/inheritance-index-hadoop-1.0.0.jar ../lab_2/test_project
```
