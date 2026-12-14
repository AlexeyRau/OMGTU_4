# Лабораторная работа 7 — простое объяснение

Разбор для тех, кому `EXPLANATION.md` показался слишком сложным.
Сначала объясняется **идея**, потом **файлы**, потом **код по шагам**.
Страшного тут мало: 90% кода — это не твоя логика, а «обвязка» Hadoop.

> Нужен разбор каждой строки `InheritanceIndexHadoop.java` с номерами строк?
> Он лежит в соседнем файле [`CODE_LINE_BY_LINE.md`](CODE_LINE_BY_LINE.md).

---

## Содержание

1. [Главная мысль](#1-главная-мысль-что-от-тебя-хотят-в-этой-лабе)
2. [MapReduce на пальцах](#2-mapreduce-на-пальцах)
3. [Про «кучу файлов»](#3-про-кучу-файлов-их-на-самом-деле-всего-три)
4. [Что происходит в `main`](#4-что-происходит-в-коде-main-по-шагам)
5. [Mapper — настоящий алгоритм](#5-mapper--вот-твой-настоящий-алгоритм)
6. [Зачем WholeFileInputFormat и RecordReader](#6-зачем-нужны-wholefileinputformat-и-recordreader-самое-непонятное-место)
7. [Reducer](#7-reducer--вторая-половина)
8. [Text, NullWritable, Context](#8-почему-вместо-string--text-nullwritable-context)
9. [removeComments и removeGenerics](#9-где-спрятана-умная-логика-и-зачем-removecomments--removegenerics)
10. [Что происходит с результатом](#10-что-происходит-с-результатом)
11. [Сборка и запуск](#11-как-собрать-и-запустить)
12. [Резюме для защиты](#12-самое-короткое-резюме-это-же-и-ответ-на-защите)

---

## 1. Главная мысль: что от тебя хотят в этой лабе

В лабах 2–6 ты делал одно и то же:

- обходил папку с `.java`;
- в каждом файле регуляркой находил `class X extends Y implements Z`;
- складывал всё в `Map<родитель, список потомков>`;
- сам придумывал, как в эту `Map` писать из потоков (synchronized, Lock, Future, очередь…).

В лабе 7 **алгоритм тот же**, меняется только «движок»:

> Ты больше не пишешь `Map` и не синхронизируешь потоки.
> Ты пишешь **две маленькие функции**, а всю работу с потоками, сортировкой
> и группировкой делает библиотека Apache Hadoop.

Эти две функции называются **Mapper** и **Reducer**. Вся лаба — про то,
чтобы понять, кто из них что делает.

---

## 2. MapReduce на пальцах

Представь, что тебе надо собрать индекс вручную, но не одному, а бригадой.

**Шаг 1. Mapper (разборщик).**
Каждому рабочему дают **один файл**. Рабочий читает его и выписывает на бумажках пары:

```text
Base        -> OnlyExtends
Base        -> Both
Flyable     -> OnlyImplements
Flyable     -> Duck
...
```

Важно: рабочий **не собирает** общий список. Он просто кидает бумажки в общую кучу.
Ему всё равно, что было в других файлах.

**Шаг 2. Shuffle & Sort (это делает Hadoop, ты это не пишешь).**
Hadoop берёт всю кучу бумажек и наводит порядок: складывает их стопками
по левому слову (ключу):

```text
Base      -> [OnlyExtends, Both, MultiLine, ...]
Flyable   -> [OnlyImplements, Both, Duck, ...]
Swimmable -> [Duck, MultiLine, ...]
```

**Шаг 3. Reducer (сборщик).**
Каждому сборщику дают **одну стопку**: ключ + список значений.
Он склеивает список в одну строку, убирает дубликаты, сортирует:

```text
Base	AbstractThing, AnotherChild, Both, ...
Flyable	Both, Duck, FromSubfolder, ...
```

Всё. Это и есть весь MapReduce. В лабах 4–6 «шаг 2» ты писал руками
(общий `Map` + синхронизация). Теперь его делает Hadoop.

Схема потока данных:

```text
файлы ──► Mapper ──► [ (Base,Both), (Flyable,Duck), ... ] ──► Hadoop группирует ──► Reducer ──► файл part-r-00000
```

---

## 3. Про «кучу файлов»: их на самом деле всего три

Посмотри на структуру:

```text
lab_7/
├── pom.xml                                  ← 1) список библиотек и правила сборки
└── src/main/
    ├── java/InheritanceIndexHadoop.java     ← 2) весь код (один файл!)
    └── resources/log4j.properties           ← 3) настройка логов, чтобы консоль не шумела
```

И всё. Больше исходников нет.

- **`target/`** — этой папки сейчас нет, её **создаст Maven** при сборке.
  Там будут `.class`-файлы и готовый `.jar`. В git её не кладут.
- Те «куча файлов» из `EXPLANATION.md` (hadoop-common, hdfs-client и т.д.) —
  это **скачанные библиотеки** в `~/.m2/repository`, ты их не пишешь и не открываешь.

Почему раньше был один `.java`, а теперь проект:

> Раньше всё было из стандартной Java (JDK). Теперь нужен Hadoop — это
> **внешняя библиотека**, её классов в JDK нет. Чтобы скачать её и собрать
> всё вместе, нужен **Maven**. Он читает `pom.xml` и делает всю грязную работу.

`pom.xml` — это буквально «паспорт проекта». Читать его целиком не надо.
Достаточно знать 4 вещи:

| Что | Зачем |
|---|---|
| `groupId/artifactId/version` | имя проекта → `inheritance-index-hadoop-1.0.0.jar` |
| `<dependency> hadoop-client` | «скачай Hadoop» |
| `maven-compiler-plugin` | «скомпилируй Java 17» |
| `maven-shade-plugin` | «вшей Hadoop **внутрь** jar», чтобы `java -jar` работал без установки Hadoop |

Вот и всё, что тебе нужно от `pom.xml` для защиты.

---

## 4. Что происходит в коде: `main` по шагам

Открой `InheritanceIndexHadoop.java`. Метод `main` (строки 40–90) —
это **настройка задания**, а не алгоритм. По шагам:

```java
// 1. Проверили аргументы: папка с .java, папка для результата
File inputDir = new File(args[0]);
File outputDir = new File(args.length > 1 ? args[1] : "hadoop-output");

// 2. Создали настройки и включили "локальный режим" (без кластера)
Configuration conf = new Configuration();
conf.set("mapreduce.framework.name", "local"); // считать на одном компьютере
conf.set("fs.defaultFS", "file:///");          // обычная файловая система, не HDFS

// 3. Удалили старую выходную папку (Hadoop не пишет в существующую!)
if (fs.exists(outputPath)) {
    fs.delete(outputPath, true);
}

// 4. Описали задание: кто маппер, кто редьюсер, как читать, куда писать
Job job = Job.getInstance(conf, "Inheritance index");
job.setMapperClass(InheritanceMapper.class);
job.setReducerClass(InheritanceReducer.class);
job.setInputFormatClass(WholeFileInputFormat.class);
job.setOutputKeyClass(Text.class);
job.setOutputValueClass(Text.class);
FileInputFormat.addInputPath(job, inputPath);
FileOutputFormat.setOutputPath(job, outputPath);

// 5. Запустили и дождались конца
boolean success = job.waitForCompletion(false);

// 6. Прочитали результат из файла и напечатали красиво
printResult(fs, outputPath);
```

Сравни с прошлой лабой:

| Было (лаб. 6) | Стало (лаб. 7) |
|---|---|
| `Files.walk` — сам обходил папки | `FileInputFormat` + `WholeFileInputFormat` |
| `Files.readString` — сам читал файл | `WholeFileRecordReader` |
| `processFile(...)` — сам строил `Map` | `InheritanceMapper` |
| `mergeInto(...)` + Lock — сам склеивал | `InheritanceReducer` (Hadoop сам группирует) |
| `join` / `latch.await` / `future.get` | `job.waitForCompletion(false)` |
| `System.out.println(map)` | Hadoop пишет в `part-r-00000`, `printResult` читает |

То есть **каждая строчка старого кода превратилась в настройку Hadoop**.
Вот и вся «сложность».

---

## 5. Mapper — вот твой настоящий алгоритм

Это маленький класс (строки 124–159). Разберём сигнатуру:

```java
public static class InheritanceMapper extends Mapper<NullWritable, Text, Text, Text>
```

Читается так: `Mapper<КлючВхода, ЗначениеВхода, КлючВыхода, ЗначениеВыхода>`.

- **Вход:** `NullWritable` — «ключа нет» (нам не важен номер строки/файла),
  `Text` — **весь текст файла** (спасибо нашему RecordReader).
- **Выход:** `Text` родитель, `Text` потомок.

Сам метод:

```java
protected void map(NullWritable key, Text value, Context context) {
    String text = removeComments(value.toString()); // убрали // и /* */
    text = removeGenerics(text);                    // убрали <T extends Number>

    Matcher m = DECLARATION.matcher(text);          // ищем "class X extends Y implements Z {"
    while (m.find()) {
        String child = m.group(2);                  // имя класса/интерфейса
        emitParents(context, child, m.group(3));    // extends
        emitParents(context, child, m.group(4));    // implements
    }
}
```

`context.write(parent, child)` — это и есть «бросить бумажку в общую кучу».
**Никакой Map здесь нет** — это и есть главное отличие от лаб 2–6.

Что делает вспомогательный `emitParents` (строки 143–158):

```java
for (String part : parentsText.split(",")) {   // "Flyable, Swimmable" → два элемента
    String parent = part.trim();
    parent = parent.substring(parent.lastIndexOf('.') + 1); // java.util.ArrayList → ArrayList
    context.write(parentKey, childValue);      // бумажка (родитель, потомок)
}
```

### Конкретный пример

Для `lab_2/test_project/TestCases.java` маппер «выплюнет» вот такие пары
(все — отдельные бумажки):

```text
Base     -> OnlyExtends
Base     -> Both
Base     -> AbstractThing
Base     -> FinalThing
Base     -> Container
Base     -> BoundedBox
Base     -> MultiLine
Base     -> StaticNested
Flyable  -> OnlyImplements
Flyable  -> Both
Flyable  -> ManyInterfaces
Flyable  -> Duck
Flyable  -> MultiLine
Flyable  -> Inner
Swimmable-> ManyInterfaces
Swimmable-> Duck
Swimmable-> MultiLine
Runnable -> ManyInterfaces
Comparable-> Pair
Container-> GenericParent
ArrayList-> Qualified
Supplier -> Qualified
...
```

---

## 6. Зачем нужны `WholeFileInputFormat` и `RecordReader` (самое непонятное место)

Стандартный Hadoop читает файл **по строкам**. И вот проблема — в тестах есть такое:

```java
class MultiLine
        extends Base
        implements Flyable,
                   Swimmable {
}
```

Если читать по строкам, маппер увидит `class MultiLine` отдельно,
`extends Base` отдельно, `implements Flyable,` отдельно.
Регулярка, которой нужна **вся** конструкция до `{`, ничего не найдёт.

Поэтому добавлены два класса, и у них чёткое разделение труда:

**`WholeFileInputFormat`** (строки 181–200) — отвечает на вопрос
«**какие файлы брать и делить ли их на части**»:

```java
listStatus(...)              // берём только файлы, заканчивающиеся на .java
isSplitable(...) { false; }  // файл НЕ режем на куски — отдаём целиком
```

**`WholeFileRecordReader`** (строки 202–247) — отвечает на вопрос
«**как прочитать файл и что отдать мапперу**»:

```java
if (processed) return false;            // файл отдаём ровно один раз
value.set(in.readAllBytes());           // прочитали ВЕСЬ файл в одну строку
```

Смысл: вместо тысячи вызовов `map()` (по строке) будет **один вызов `map()`
на файл**, и в `value` будет весь текст.

> Простая аналогия: обычный Hadoop режет книгу на страницы, а нам нужна
> вся книга целиком, чтобы прочитать оглавление. Поэтому мы говорим:
> «не режь, дай всю книгу».

На защите можно сказать так: *«Стандартный TextInputFormat читает по строкам,
а объявления классов могут быть разнесены на несколько строк, поэтому я написал
свой InputFormat, который не делит файл и читает его целиком через RecordReader»*.
Этого достаточно.

---

## 7. Reducer — вторая половина

Между Mapper и Reducer Hadoop сам делает группировку (тот самый «шаг 2»).
Reducer получает **один ключ и список всех значений**:

```java
protected void reduce(Text key, Iterable<Text> values, Context context) {
    TreeSet<String> children = new TreeSet<>();  // TreeSet = автоматически без дублей + сортировка
    for (Text value : values) {
        children.add(value.toString());
    }
    result.set(String.join(", ", children));     // [Both, Duck, ...] → "Both, Duck, ..."
    context.write(key, result);                  // пишем строку результата
}
```

- `Iterable<Text> values` — это и есть та «стопка» с бумажками для конкретного ключа.
- `TreeSet` заодно решает две задачи: убирает дубликаты (`Both` мог прийти
  из двух мест) и сортирует по алфавиту.
- `context.write` здесь пишет уже **в файл результата**, а не в кучу.

Пример: для ключа `Flyable` придёт
`[Both, Duck, FromSubfolder, Inner, ManyInterfaces, MultiLine, OnlyImplements, ...]`,
а на выходе будет одна строка.

---

## 8. Почему вместо `String` — `Text`, `NullWritable`, `Context`

Это не «новый синтаксис», а типы Hadoop — запомни как факт:

| Тип | Что это | Аналог |
|---|---|---|
| `Text` | строка, которую можно превратить в байты | `String` |
| `NullWritable` | «пусто», ключа нет | `null`, но типобезопасно |
| `Context` | «коробка для результатов», куда кидаешь пары | раньше это был твой `Map` |
| `Configuration` | набор настроек задания | `Properties` |
| `Job` | описание задания (кто маппер, куда писать) | раньше — твой `main` |

Почему `Text`, а не `String`: данные в Hadoop передаются между машинами/задачами,
и им нужно уметь **сериализоваться в байты**. `String` этого «из коробки»
не гарантирует, а `Text` — да.

---

## 9. Где спрятана «умная» логика (и зачем `removeComments` / `removeGenerics`)

Вот это как раз самое интересное и полезное для защиты (строки 249–260):

```java
private static String removeComments(String text) {
    return text.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//.*", "");
}

private static String removeGenerics(String text) {
    // повторяем, пока есть что удалять: <T>, <Map<String, List<Integer>>>
    do { previous = text; text = text.replaceAll("<[^<>]*>", ""); }
    while (!text.equals(previous));
    return text;
}
```

**Зачем `removeComments`?** В тестах есть:

```java
// class LineComment extends Base {}
/* class BlockComment extends Base {} */
```

Если не убрать комментарии, программа «найдёт» классы, которых нет.
Убираем `//...` и `/*...*/` **до** поиска.

**Зачем `removeGenerics`?** Смотри:

```java
class BoundedBox<T extends Number> extends Base {}
```

Здесь слово `extends` встречается **внутри generic-параметра** (`T extends Number`),
а не в объявлении класса! Без удаления `<T extends Number>` регулярка либо
создаст фальшивую связь `Number -> BoundedBox`, либо вообще не распознает
`BoundedBox`. После удаления generics остаётся чистое:

```java
class BoundedBox extends Base {}
```

И ещё: `removeGenerics` вызывается в цикле, потому что generics бывают
**вложенные**: `<Map<String, List<Integer>>>`. За один проход такое не снять.

Регулярка `DECLARATION` (строки 33–38) — это та же, что была в лабе 2,
просто с группами:

```text
\b(class|interface)\s+(\w+)         ← 1: ключевое слово, 2: имя
(?:extends\s+([^{]+?))?             ← 3: список extends
(?:implements\s+([^{]+?))?          ← 4: список implements
(?:permits\s+[^{]+?)?               ← sealed-классы, пропускаем
\{                                   ← объявление заканчивается на {
```

---

## 10. Что происходит с результатом

Hadoop **не печатает в консоль**. Он пишет результат в **папку**
(по умолчанию `hadoop-output`), а внутри создаёт файл `part-r-00000`
(`r` = от reducer). Формат — ключ и значение через **табуляцию**:

```text
Base	AbstractThing, AnotherChild, Both, BoundedBox, ...
Flyable	Both, Duck, FromSubfolder, ...
```

Поэтому в конце `main` вызывается `printResult` (строки 92–122), который:

1. находит в выходной папке файлы `part-*`;
2. читает каждую строку;
3. режет её по символу `\t`;
4. печатает в привычном виде `Base <- ...` и считает итоги.

Это надо, чтобы вывод выглядел как в лабах 2–6. Если препод спросит — так
и говори: *«Hadoop пишет результат в part-файл, а я его дополнительно читаю
и печатаю в консоль в старом формате»*.

---

## 11. Как собрать и запустить

Нужны **JDK 17+** и **Maven**.

```bash
cd lab_7
mvn clean package
```

Maven сам скачает Hadoop (первый раз долго, потом из кэша) и соберёт:

```text
target/inheritance-index-hadoop-1.0.0.jar
```

Запуск:

```bash
java -jar target/inheritance-index-hadoop-1.0.0.jar ../lab_2/test_project
```

Ожидаемый вывод (пример):

```text
Base <- AbstractThing, AnotherChild, Both, BoundedBox, Container, FinalThing, FromSubfolder, MultiLine, OnlyExtends, StaticNested
Flyable <- Both, Duck, FromSubfolder, Inner, ManyInterfaces, MultiLine, OnlyImplements
Swimmable <- Duck, ManyInterfaces, MultiLine
Всего родителей: 8
Всего детей: 25
```

Предупреждения про `sun.misc.Unsafe` — **не ошибки**, это Hadoop старый,
просто игнорируй.

---

## 12. Самое короткое резюме (это же и ответ на защите)

> Алгоритм тот же, что в лабах 2–6, но выполняется на Hadoop MapReduce
> в локальном режиме. `InheritanceMapper` получает целый `.java`-файл
> (через мой `WholeFileInputFormat`/`RecordReader`, чтобы не резать объявления
> по строкам), убирает комментарии и generics, находит объявления и для каждой
> связи выдаёт пару `родитель → потомок`. Hadoop сам группирует пары по ключу,
> а `InheritanceReducer` склеивает потомков, убирает дубликаты через `TreeSet`
> и сортирует. Результат Hadoop пишет в `hadoop-output/part-r-00000`, откуда
> `printResult` печатает его в консоль. Ручные потоки, очереди и синхронизация
> из лабы 6 больше не нужны — их заменили `Job` и `waitForCompletion`.
> Проект на Maven, потому что понадобилась внешняя библиотека `hadoop-client`.
