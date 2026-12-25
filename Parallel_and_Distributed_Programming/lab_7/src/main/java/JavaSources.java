import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.type.ClassOrInterfaceType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

public class JavaSources {
    // Одна связь в обратном индексе, например Base <- Both.
    public record Relation(String parent, String child) {}

    // Каждый исполнитель создаёт свой экземпляр парсера.
    private final JavaParser parser = new JavaParser(new ParserConfiguration()
            .setLanguageLevel(ParserConfiguration.LanguageLevel.BLEEDING_EDGE)
            .setStoreTokens(false));

    public static List<Path> findFiles(Path root) throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            return paths.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".java"))
                    .toList();
        }
    }

    public List<Relation> parse(Path file) throws IOException {
        ParseResult<CompilationUnit> result = parser.parse(file);
        if (!result.isSuccessful()) {
            throw new IOException("Не удалось разобрать " + file + ": " + result.getProblems().get(0));
        }

        CompilationUnit unit = result.getResult().orElseThrow();
        List<Relation> relations = new ArrayList<>();
        for (ClassOrInterfaceDeclaration type : unit.findAll(ClassOrInterfaceDeclaration.class)) {
            String child = type.getNameAsString();
            for (ClassOrInterfaceType parent : type.getExtendedTypes()) {
                relations.add(new Relation(parent.getNameAsString(), child));
            }
            for (ClassOrInterfaceType parent : type.getImplementedTypes()) {
                relations.add(new Relation(parent.getNameAsString(), child));
            }
        }
        return List.copyOf(relations);
    }
}
