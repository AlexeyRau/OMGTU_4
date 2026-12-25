import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.FileSystem;
import org.apache.hadoop.io.LongWritable;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.Job;
import org.apache.hadoop.mapreduce.Mapper;
import org.apache.hadoop.mapreduce.Reducer;
import org.apache.hadoop.mapreduce.lib.input.NLineInputFormat;
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;

public class InheritanceIndexHadoop {
    private enum Counters { RELATIONS }

    public static class SourceMapper extends Mapper<LongWritable, Text, Text, Text> {
        private final JavaSources sources = new JavaSources();

        @Override
        protected void map(LongWritable offset, Text uri, Context context)
                throws IOException, InterruptedException {
            Path file = Path.of(URI.create(uri.toString()));
            for (JavaSources.Relation relation : sources.parse(file)) {
                context.write(new Text(relation.parent()), new Text(relation.child()));
            }
        }
    }

    public static class IndexReducer extends Reducer<Text, Text, Text, Text> {
        @Override
        protected void reduce(Text parent, Iterable<Text> children, Context context)
                throws IOException, InterruptedException {
            TreeSet<String> unique = new TreeSet<>();
            for (Text child : children) {
                unique.add(child.toString());
            }
            context.write(parent, new Text(String.join(", ", unique)));
            context.getCounter(Counters.RELATIONS).increment(unique.size());
        }
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args.length > 0 ? args[0] : ".");
        List<Path> files = JavaSources.findFiles(root);

        Configuration conf = new Configuration();
        conf.set("mapreduce.framework.name", "local");
        conf.set("fs.defaultFS", "file:///");
        conf.set("mapreduce.output.textoutputformat.separator", " <- ");
        conf.setInt("mapreduce.local.map.tasks.maximum", 4);
        conf.setInt("mapreduce.task.io.sort.mb", 16);

        Path temp = Files.createTempDirectory(Path.of(".").toAbsolutePath().normalize(), "index-hadoop-");
        conf.set("hadoop.tmp.dir", temp.toString());
        try {
            // Одна строка содержит путь к целому файлу, включая многострочные объявления.
            Path input = temp.resolve("sources.txt");
            Files.write(input, files.stream().map(file -> file.toUri().toASCIIString()).toList());
            Path output = args.length > 1 ? Path.of(args[1]) : temp.resolve("output");

            Job job = Job.getInstance(conf, "Inheritance index");
            job.setJarByClass(InheritanceIndexHadoop.class);
            job.setInputFormatClass(NLineInputFormat.class);
            NLineInputFormat.setNumLinesPerSplit(job, Math.max(1, (files.size() + 3) / 4));
            NLineInputFormat.addInputPath(job, new org.apache.hadoop.fs.Path(input.toUri()));
            FileOutputFormat.setOutputPath(job, new org.apache.hadoop.fs.Path(output.toUri()));

            job.setMapperClass(SourceMapper.class);
            job.setReducerClass(IndexReducer.class);
            job.setNumReduceTasks(1);
            job.setOutputKeyClass(Text.class);
            job.setOutputValueClass(Text.class);

            if (!job.waitForCompletion(true)) {
                throw new IOException("Задание Hadoop завершилось с ошибкой");
            }
            try (Stream<String> lines = Files.lines(output.resolve("part-r-00000"))) {
                lines.forEach(System.out::println);
            }
            long total = job.getCounters().findCounter(Counters.RELATIONS).getValue();
            System.out.println("Всего детей: " + total);
        } finally {
            // Удаляем только свою временную папку. Явно заданный каталог результата сохраняется.
            FileSystem.getLocal(conf).delete(new org.apache.hadoop.fs.Path(temp.toUri()), true);
        }
    }
}
