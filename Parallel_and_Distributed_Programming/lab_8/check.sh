#!/usr/bin/env bash
# Запускать после ./mvnw package
set -euo pipefail
cd "$(dirname "$0")"
work=$(mktemp -d "$PWD/target/check.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT

check_index() {
    local source=$1
    echo "Проверка каталога $source"
    for workers in 1 4; do
        java -jar target/lab_8.jar "$source" "$workers" > "$work/akka"
        diff -u "$work/expected" "$work/akka"
    done
}

cat > "$work/expected" <<'INDEX'
ArrayList <- Qualified
Base <- AbstractThing, AnotherChild, Both, BoundedBox, Container, FinalThing, FromSubfolder, MultiLine, OnlyExtends, StaticNested
Comparable <- Pair
Container <- GenericParent
Flyable <- Both, Duck, FromSubfolder, Inner, ManyInterfaces, MultiLine, OnlyImplements
Runnable <- ManyInterfaces
Supplier <- Qualified
Swimmable <- Duck, ManyInterfaces, MultiLine
Всего детей: 25
INDEX
check_index test_project

mkdir "$work/empty"
echo 'Всего детей: 0' > "$work/expected"
check_index "$work/empty"

src="$work/Пример с пробелами"
mkdir -p "$src/sub"
cat > "$src/First.java" <<'JAVA'
class First extends Base implements A, B {
    String example = "class Fake extends Base {}";
}
JAVA
cp "$src/First.java" "$src/sub/Copy.java"
echo 'class Second extends Base {}' > "$src/sub/Second.java"
echo 'class NoParents {}' > "$src/Empty.java"
echo 'class Ignored extends Base {}' > "$src/Other.txt"
cat > "$work/expected" <<'INDEX'
A <- First
B <- First
Base <- First, Second
Всего детей: 4
INDEX
check_index "$src"
echo 'Все проверки пройдены.'
