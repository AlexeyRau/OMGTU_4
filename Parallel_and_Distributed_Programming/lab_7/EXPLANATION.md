# Лабораторная работа 7. Что нового по сравнению с предыдущими работами

Ниже — разбор только нововведений 7-й лабораторной. Базовый Java, `Map`, потоки, регулярные выражения и материал прошлых лабораторных здесь не объясняется.

---

## 1. Главное нововведение: это теперь Maven-проект, а не один `.java`-файл

Раньше было так:

```text
lab_6/
└── InheritanceIndexQueues.java
```

Теперь так:

```text
lab_7/
├── pom.xml
├── README.md
└── src/
    └── main/
        ├── java/
        │   └── InheritanceIndexHadoop.java
        └── resources/
            └── log4j.properties
```

Почему так:

- появилась внешняя библиотека Hadoop;
- её классов нет в стандартной JDK;
- значит, нужен инструмент, который скачает зависимости, скомпилирует код и соберёт jar;
- этот инструмент — Maven;
- `pom.xml` — его конфигурация;
- `src/main/java` — исходники;
- `src/main/resources` — не-Java файлы, которые должны попасть в classpath;
- `target` — папка, которую Maven создаёт при сборке.

---

## 2. Что такое `pom.xml`

`pom.xml` — это Project Object Model. По смыслу — «паспорт проекта + список зависимостей + инструкции по сборке».

Раньше ты запускал:

```bash
javac InheritanceIndexQueues.java
java InheritanceIndexQueues
```

Теперь `javac` напрямую уже неудобен: нужно вручную указывать десятки jar-файлов Hadoop. Maven делает это сам.

### 2.1. Координаты проекта

```xml
<groupId>ru.omgtu.pdp</groupId>
<artifactId>inheritance-index-hadoop</artifactId>
<version>1.0.0</version>
<packaging>jar</packaging>
```

Это уникальное имя проекта:

```text
groupId    — группа/организация
artifactId — имя проекта
version    — версия
packaging  — что собираем: jar
```

Из `artifactId` и `version` получается имя итогового файла:

```text
inheritance-index-hadoop-1.0.0.jar
```

### 2.2. Свойства

```xml
<properties>
    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
    <maven.compiler.release>17</maven.compiler.release>
    <hadoop.version>3.4.3</hadoop.version>
</properties>
```

- `sourceEncoding` — исходники в UTF-8;
- `maven.compiler.release=17` — компилировать в байткод Java 17;
- `hadoop.version` — версия Hadoop в одном месте. Потом используется как `${hadoop.version}`.

### 2.3. Зависимости

```xml
<dependency>
    <groupId>org.apache.hadoop</groupId>
    <artifactId>hadoop-client</artifactId>
    <version>${hadoop.version}</version>
</dependency>
```

Это главное нововведение.

`hadoop-client` — не один jar, а «набор» Hadoop-клиента. Maven вместе с ним скачивает ещё кучу транзитивных зависимостей:

- `hadoop-common`;
- `hadoop-mapreduce-client-core`;
- `hadoop-hdfs-client`;
- `hadoop-yarn-client`;
- и другие.

Почему используется `hadoop-client`, а не отдельные модули: для лабораторной проще подключить один агрегирующий артефакт. В реальном проекте можно было бы подключить только `hadoop-common` и `hadoop-mapreduce-client-core`, но тогда пришлось бы аккуратнее собирать зависимости.

Все скачанные jar-файлы лежат в:

```text
~/.m2/repository/
```

Поэтому первая сборка долгая, а последующие — быстрые.

### 2.4. Плагины сборки

В `build/plugins` два плагина.

#### `maven-compiler-plugin`

```xml
<plugin>
    <groupId>org.apache.maven.plugins</groupId>
    <artifactId>maven-compiler-plugin</artifactId>
    <version>3.14.0</version>
</plugin>
```

Он компилирует `src/main/java` в `.class`-файлы.

#### `maven-shade-plugin`

Это самое важное для запуска.

```xml
<artifactId>maven-shade-plugin</artifactId>
```

Обычный jar содержит только **твои** классы. Но нашей программе нужны классы Hadoop. Если собрать обычный jar, то при запуске:

```bash
java -jar inheritance-index-hadoop-1.0.0.jar
```

будет ошибка `NoClassDefFoundError`, потому что Hadoop-классов рядом нет.

`maven-shade-plugin` делает **fat jar**: берёт твой jar, распаковывает в него все зависимости Hadoop и запаковывает обратно.

Получается один большой jar, внутри которого уже всё есть.

### 2.5. Настройка Shade

```xml
<execution>
    <phase>package</phase>
    <goals>
        <goal>shade</goal>
    </goals>
```

Это означает: выполнить Shade на этапе `package`, то есть когда Maven собирает jar.

```xml
<createDependencyReducedPom>false</createDependencyReducedPom>
```

Shade по умолчанию любит переписывать `pom.xml`, убирая из него уже «вшитые» зависимости. Мы это отключаем, чтобы `pom.xml` оставался исходным.

#### Фильтры

```xml
<filters>
    <filter>
        <artifact>*:*</artifact>
        <excludes>
            <exclude>META-INF/*.SF</exclude>
            <exclude>META-INF/*.DSA</exclude>
            <exclude>META-INF/*.RSA</exclude>
        </excludes>
    </filter>
</filters>
```

Это удаление цифровых подписей из зависимостей.

Jar-файлы библиотек часто подписаны. Когда Shade перепаковывает их в один jar, подписи становятся недействительными, и Java может выдать ошибку безопасности. Поэтому подписи удаляются.

#### `ManifestResourceTransformer`

```xml
<transformer implementation="org.apache.maven.plugins.shade.resource.ManifestResourceTransformer">
    <mainClass>InheritanceIndexHadoop</mainClass>
</transformer>
```

Он прописывает в `META-INF/MANIFEST.MF` строку:

```text
Main-Class: InheritanceIndexHadoop
```

Благодаря этому `java -jar ...` знает, какой класс запускать.

#### `ServicesResourceTransformer`

```xml
<transformer implementation="org.apache.maven.plugins.shade.resource.ServicesResourceTransformer"/>
```

В jar-файлах есть служебные файлы:

```text
META-INF/services/...
```

Если несколько зависимостей имеют файлы с одинаковым именем, при перепаковке они могут затереть друг друга. Этот трансформер их **объединяет**.

#### `Multi-Release`

```xml
<manifestEntries>
    <Multi-Release>true</Multi-Release>
</manifestEntries>
```

Некоторые библиотеки кладут часть классов в специальные папки:

```text
META-INF/versions/18/...
```

Это multi-release jar: разные классы для разных версий Java.

Если в манифесте нет `Multi-Release: true`, JVM эти классы не увидит. В нашем случае без этого была ошибка:

```text
ServiceConfigurationError: Provider ... not found
```

То есть `pom.xml` здесь — не просто «список библиотек», а ещё и настройка того, как именно собрать рабочий jar.

---

## 3. Что такое `src/main/resources`

`resources` — это папка для файлов, которые **не являются Java-кодом**, но должны оказаться в classpath.

У нас там лежит:

```text
log4j.properties
```

Maven при сборке копирует содержимое `src/main/resources` в:

```text
target/classes/
```

а потом всё это попадает в jar в корень.

То есть файл:

```text
lab_7/src/main/resources/log4j.properties
```

внутри jar будет лежать как:

```text
log4j.properties
```

### Зачем `log4j.properties`

Hadoop использует библиотеку логирования Log4j 1.x.

Если конфигурации нет, при запуске появляется:

```text
log4j:WARN No appenders could be found for logger ...
log4j:WARN Please initialize the log4j system properly.
```

Это не ошибка, но шум.

Файл:

```properties
log4j.rootLogger=ERROR, console
log4j.appender.console=org.apache.log4j.ConsoleAppender
log4j.appender.console.target=System.err
log4j.appender.console.layout=org.apache.log4j.PatternLayout
log4j.appender.console.layout.ConversionPattern=%d{HH:mm:ss} %-5p %c{1} - %m%n
```

говорит:

- показывать только сообщения уровня `ERROR`;
- выводить их в консоль;
- формат строки — время, уровень, класс, сообщение.

Наша программа этот файл напрямую не читает. Его автоматически находит Log4j через classpath.

То есть `resources` — это нововведение не Hadoop, а Maven: стандартное место для конфигов, которые должны быть доступны во время выполнения.

---

## 4. Что такое `target`

`target` — это папка, которую Maven создаёт сам. В git она не нужна, поэтому добавлена в `.gitignore`:

```gitignore
lab_7/target/
lab_7/hadoop-output/
```

Внутри после сборки появляется:

```text
target/
├── classes/
│   ├── InheritanceIndexHadoop.class
│   ├── InheritanceIndexHadoop$InheritanceMapper.class
│   ├── ...
│   └── log4j.properties
├── inheritance-index-hadoop-1.0.0.jar
├── original-inheritance-index-hadoop-1.0.0.jar
└── maven-archiver/
```

- `classes` — скомпилированные классы и скопированные ресурсы;
- `inheritance-index-hadoop-1.0.0.jar` — итоговый fat jar;
- `original-...jar` — исходный «тонкий» jar до Shade;
- `maven-archiver` — служебные файлы Maven.

---

## 5. Как изменился код по сравнению с прошлыми лабораторными

Раньше `main` делал всё сам:

```text
обойти файлы
создать потоки/очереди
защитить Map
собрать результаты
дождаться завершения
напечатать индекс
```

Теперь `main` — это в основном **настройка Hadoop-задания**, а алгоритм разнесён на Mapper и Reducer.

### 5.1. Было: `processFile` строил Map

В прошлых лабораторных был метод вроде:

```java
private static Map<String, List<String>> processFile(Path file)
```

Он читал файл и сразу строил локальный `Map`:

```text
родитель -> список потомков
```

### 5.2. Стало: Mapper не строит Map

Теперь Mapper не собирает Map. Он просто для каждой найденной связи отправляет пару:

```java
context.write(parentKey, childValue);
```

То есть:

```text
Base    -> Both
Flyable -> Both
Flyable -> Duck
```

Никакого `Map`, `getOrDefault`, `mergeInto` в Mapper нет.

Группировкой занимается Hadoop.

Это ключевое изменение:

> Раньше мы сами собирали Map. Теперь мы только выдаём отдельные пары, а Hadoop сам группирует их по ключу.

### 5.3. Было: главный поток ждал `join()` / `latch.await()`

Стало:

```java
job.waitForCompletion(false);
```

Это новый способ дождаться завершения вычислений. Вместо `Thread.join`, `CountDownLatch`, `Future.get()` теперь один вызов Hadoop.

### 5.4. Было: `Files.walk` + `Files.readString`

Стало:

- `FileInputFormat` сам обходит папку;
- `WholeFileInputFormat` фильтрует `.java`;
- `WholeFileRecordReader` читает файл целиком.

То есть обход файлов и чтение теперь делегированы Hadoop.

### 5.5. Появились `Configuration` и локальный режим

```java
Configuration conf = new Configuration();
conf.set("mapreduce.framework.name", "local");
conf.set("fs.defaultFS", "file:///");
```

Это чисто Hadoop-нововведение.

- `Configuration` — настройки задания;
- `local` — работать без кластера;
- `file:///` — использовать локальную файловую систему вместо HDFS.

В прошлых лабораторных такого не было, потому что не было Hadoop.

### 5.6. Появился `Job`

```java
Job job = Job.getInstance(conf, "Inheritance index");
```

`Job` — это описание задания для Hadoop.

В него мы кладём:

```java
job.setMapperClass(InheritanceMapper.class);
job.setReducerClass(InheritanceReducer.class);
job.setInputFormatClass(WholeFileInputFormat.class);
job.setOutputKeyClass(Text.class);
job.setOutputValueClass(Text.class);
```

Раньше ничего этого не было: мы просто запускали методы Java.

Теперь Hadoop должен знать:

- какой класс выполняет Map;
- какой класс выполняет Reduce;
- как читать вход;
- какие типы у результата.

### 5.7. Появились `Text` и `NullWritable`

Раньше везде был `String`.

В Hadoop строки передаются через `Text`:

```java
private final Text parentKey = new Text();
private final Text childValue = new Text();
```

`Text` — это сериализуемая строка Hadoop. Она нужна, потому что данные передаются между задачами и должны уметь превращаться в байты.

`NullWritable` — пустой ключ. Используется, когда ключ не нужен. У нас Mapper получает файл целиком, и отдельного ключа для файла нет.

### 5.8. Появился `Context`

```java
protected void map(..., Context context)
```

`Context` — это новый объект, через который Mapper и Reducer пишут результат:

```java
context.write(key, value);
```

Раньше результат складывался в `Map`. Теперь он отправляется в Hadoop через `Context`.

### 5.9. Появились `WholeFileInputFormat` и `RecordReader`

Это тоже полностью новое.

Стандартный Hadoop читает файлы по строкам. Нам это не подходит, потому что в тестах есть:

```java
class MultiLine
        extends Base
        implements Flyable,
                   Swimmable {
}
```

Если читать по строкам, Mapper увидит только `class MultiLine`.

Поэтому добавлены два класса:

#### `WholeFileInputFormat`

Отвечает за то, **какие файлы брать и как их делить**.

```java
protected boolean isSplitable(...) {
    return false;
}
```

Файл не делится на части.

#### `WholeFileRecordReader`

Отвечает за то, **как прочитать один файл и выдать его Mapper-у**.

```java
value.set(in.readAllBytes());
```

Прочитать весь файл и отдать как одно значение `Text`.

Это замена старому:

```java
Files.readString(file)
```

Только теперь чтение встроено в Hadoop.

### 5.10. Изменился вывод результата

Раньше программа сама печатала Map в консоль.

Теперь Hadoop пишет результат в файл:

```text
hadoop-output/part-r-00000
```

Внутри формат:

```text
Base	Both
Flyable	Both, Duck
```

Ключ и значение разделены табуляцией.

Поэтому появился метод `printResult`, который:

- находит файлы `part-*`;
- читает их;
- разбивает строки по табуляции;
- печатает в старом привычном виде:

```text
Base <- Both
Flyable <- Both, Duck
```

Это ещё одно нововведение: результат теперь не в памяти, а в файловой системе.

### 5.11. Появилась очистка выходной папки

```java
if (fs.exists(outputPath)) {
    fs.delete(outputPath, true);
}
```

Hadoop не запускает задание, если выходная папка уже существует. Поэтому её нужно удалить перед запуском.

В прошлых лабораторных такого не было.

### 5.12. Появился `setJarByClass`

```java
job.setJarByClass(InheritanceIndexHadoop.class);
```

Это говорит Hadoop, в каком jar-файле лежит код задания.

В локальном режиме это не так критично, но это стандартная настройка Hadoop-задания.

### 5.13. Появилась фильтрация `.java` на уровне InputFormat

```java
.filter(file -> file.getPath().getName().endsWith(".java"))
```

Раньше фильтрация была в `Files.walk`.

Теперь она находится в `WholeFileInputFormat.listStatus`.

Плюс добавлен рекурсивный обход:

```java
FileInputFormat.setInputDirRecursive(job, true);
```

---

## 6. Сравнение старой и новой схемы

### Было

```text
main
 ├── Files.walk
 ├── Thread / Executor / Queue
 ├── processFile -> Map
 ├── mergeInto -> общий Map
 ├── join / latch / Future.get
 └── печать Map
```

### Стало

```text
main
 ├── Configuration
 ├── Job
 │    ├── Mapper
 │    ├── Reducer
 │    ├── InputFormat
 │    └── OutputFormat
 ├── job.waitForCompletion
 └── чтение part-файла и печать

InheritanceMapper
 └── файл -> пары (родитель, потомок)

InheritanceReducer
 └── (родитель, [потомки]) -> строка
```

То есть код стал не «больше», а **по-другому организован**:

- логика разбора файла осталась похожей;
- но она теперь находится в Mapper;
- логика объединения и сортировки — в Reducer;
- управление выполнением — у Hadoop.

---

## 7. Как теперь собирать и запускать

### Сборка

```bash
cd lab_7
mvn clean package
```

Что делает Maven:

```text
clean    — удаляет target
compile  — компилирует src/main/java
resources — копирует src/main/resources в target/classes
package  — собирает jar
shade    — вшивает зависимости Hadoop в fat jar
```

### Запуск

```bash
java -jar target/inheritance-index-hadoop-1.0.0.jar ../lab_2/test_project
```

Второй вариант — через установленный Hadoop:

```bash
hadoop jar target/inheritance-index-hadoop-1.0.0.jar InheritanceIndexHadoop ../lab_2/test_project
```

Разница:

- `java -jar` использует fat jar, где Hadoop уже внутри;
- `hadoop jar` использует Hadoop-библиотеки, установленные в системе.

---

## 8. Самое короткое резюме нововведений

1. **Maven** — вместо `javac` вручную.
2. **`pom.xml`** — зависимости, версия Java, сборка, fat jar.
3. **`src/main/java`** — стандартное место для исходников.
4. **`src/main/resources`** — конфиги, которые попадают в classpath; у нас `log4j.properties`.
5. **`target`** — сгенерированные классы и jar; в git не нужен.
6. **`hadoop-client`** — библиотека Hadoop, которой раньше не было.
7. **`maven-shade-plugin`** — собирает fat jar, чтобы работал `java -jar`.
8. **`Configuration`, `Job`, `Mapper`, `Reducer`** — новый способ организовать вычисление.
9. **`Text`, `NullWritable`, `Context`** — типы Hadoop вместо обычных `String`/`Map`.
10. **`WholeFileInputFormat` и `RecordReader`** — замена `Files.readString`, чтобы читать файл целиком.
11. **`waitForCompletion`** — замена `join`/`latch`/`Future.get`.
12. **`part-r-00000`** — Hadoop пишет результат в файл, а не в консоль.
13. **Локальный режим** — `mapreduce.framework.name=local` и `fs.defaultFS=file:///`.
14. **Удаление выходной папки** — требование Hadoop.

---

## 9. Что сказать на защите

Если спросят «что нового по сравнению с предыдущими лабораторными», можно ответить так:

> Проект переведён на Maven, потому что появилась внешняя зависимость Hadoop. В `pom.xml` подключён `hadoop-client`, а `maven-shade-plugin` собирает fat jar с зависимостями. Код разделён на Mapper и Reducer: Mapper выдаёт пары «родитель — потомок», Reducer группирует их по ключу. Вместо ручных потоков и очередей используется Hadoop Job и `waitForCompletion`. Так как стандартный InputFormat читает по строкам, добавлен свой `WholeFileInputFormat` с `RecordReader`, который читает файл целиком. Результат Hadoop пишет в `part-r-00000`, поэтому программа дополнительно читает его и печатает в консоль.
