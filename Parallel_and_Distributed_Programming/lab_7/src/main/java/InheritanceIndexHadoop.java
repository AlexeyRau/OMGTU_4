import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.FileUtil;
import org.apache.hadoop.io.LongWritable;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.Job;
import org.apache.hadoop.mapreduce.Mapper;
import org.apache.hadoop.mapreduce.Reducer;
import org.apache.hadoop.mapreduce.lib.input.NLineInputFormat;
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import java.util.stream.Stream;

public class InheritanceIndexHadoop {
    public static class IndexMapper extends Mapper<LongWritable, Text, Text, Text> {
        private final JavaParser parser = new JavaParser(new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.BLEEDING_EDGE)
                .setStoreTokens(false));

        @Override
        protected void map(LongWritable offset, Text file, Context context)
                throws IOException, InterruptedException {
            var result = parser.parse(Path.of(file.toString()));
            if (!result.isSuccessful()) {
                throw new IOException("Ошибка разбора " + file + ": " + result.getProblems().get(0));
            }

            var unit = result.getResult().orElseThrow();
            for (var type : unit.findAll(ClassOrInterfaceDeclaration.class)) {
                Text child = new Text(type.getNameAsString());
                for (ClassOrInterfaceType parent : type.getExtendedTypes()) {
                    context.write(new Text(parent.getNameAsString()), child);
                }
                for (ClassOrInterfaceType parent : type.getImplementedTypes()) {
                    context.write(new Text(parent.getNameAsString()), child);
                }
            }
        }
    }

    public static class IndexReducer extends Reducer<Text, Text, Text, Text> {
        @Override
        protected void reduce(Text parent, Iterable<Text> children, Context context)
                throws IOException, InterruptedException {
            TreeSet<String> names = new TreeSet<>();
            for (Text child : children) {
                names.add(child.toString());
            }
            context.write(parent, new Text(String.join(", ", names)));
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1 || !Files.isDirectory(Path.of(args[0]))) {
            throw new IllegalArgumentException("Укажите путь к папке с исходниками Java");
        }

        Path work = Files.createTempDirectory("inheritance-");
        try {
            Path input = work.resolve("files.txt");
            Path output = work.resolve("output");
            try (Stream<Path> paths = Files.walk(Path.of(args[0]).toAbsolutePath())) {
                Files.write(input, paths.filter(Files::isRegularFile)
                        .filter(path -> path.toString().endsWith(".java"))
                        .map(Path::toString)
                        .toList());
            }

            Configuration conf = new Configuration();
            conf.set("fs.defaultFS", "file:///");
            conf.set("mapreduce.framework.name", "local");
            conf.setInt("mapreduce.local.map.tasks.maximum", 4);
            conf.set("mapreduce.output.textoutputformat.separator", " <- ");

            Job job = Job.getInstance(conf, "Inheritance index");
            job.setJarByClass(InheritanceIndexHadoop.class);
            job.setMapperClass(IndexMapper.class);
            job.setReducerClass(IndexReducer.class);
            job.setNumReduceTasks(1);
            job.setOutputKeyClass(Text.class);
            job.setOutputValueClass(Text.class);

            job.setInputFormatClass(NLineInputFormat.class);
            NLineInputFormat.addInputPath(job, new org.apache.hadoop.fs.Path(input.toUri()));
            NLineInputFormat.setNumLinesPerSplit(job, 500);
            FileOutputFormat.setOutputPath(job, new org.apache.hadoop.fs.Path(output.toUri()));

            if (!job.waitForCompletion(true)) {
                throw new IOException("Задание Hadoop завершилось с ошибкой");
            }
            Files.copy(output.resolve("part-r-00000"), System.out);
        } finally {
            FileUtil.fullyDelete(work.toFile());
        }
    }
}
