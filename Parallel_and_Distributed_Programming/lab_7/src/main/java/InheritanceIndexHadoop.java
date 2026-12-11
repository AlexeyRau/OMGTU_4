import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.FSDataInputStream;
import org.apache.hadoop.fs.FileStatus;
import org.apache.hadoop.fs.FileSystem;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.io.NullWritable;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.InputSplit;
import org.apache.hadoop.mapreduce.Job;
import org.apache.hadoop.mapreduce.JobContext;
import org.apache.hadoop.mapreduce.Mapper;
import org.apache.hadoop.mapreduce.RecordReader;
import org.apache.hadoop.mapreduce.Reducer;
import org.apache.hadoop.mapreduce.TaskAttemptContext;
import org.apache.hadoop.mapreduce.lib.input.FileInputFormat;
import org.apache.hadoop.mapreduce.lib.input.FileSplit;
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat;

public class InheritanceIndexHadoop {

    private static final Pattern DECLARATION = Pattern.compile(
        "\\b(class|interface)\\s+(\\w+)\\s*"
        + "(?:extends\\s+([^{]+?))?\\s*"
        + "(?:implements\\s+([^{]+?))?\\s*"
        + "(?:permits\\s+[^{]+?)?\\s*\\{"
    );

    public static void main(String[] args) throws Exception {
        long startNanos = System.nanoTime();

        if (args.length < 1) {
            System.err.println("Использование: java -jar inheritance-index-hadoop.jar "
                    + "<каталог с .java> [каталог результата]");
            System.exit(1);
        }

        File inputDir = new File(args[0]);
        if (!inputDir.isDirectory()) {
            System.err.println("Каталог не найден: " + inputDir.getAbsolutePath());
            System.exit(1);
        }

        File outputDir = new File(args.length > 1 ? args[1] : "hadoop-output");

        Configuration conf = new Configuration();
        conf.set("mapreduce.framework.name", "local");
        conf.set("fs.defaultFS", "file:///");

        Path inputPath = new Path(inputDir.getAbsolutePath());
        Path outputPath = new Path(outputDir.getAbsolutePath());

        FileSystem fs = outputPath.getFileSystem(conf);
        if (fs.exists(outputPath)) {
            fs.delete(outputPath, true);
        }

        Job job = Job.getInstance(conf, "Inheritance index");
        job.setJarByClass(InheritanceIndexHadoop.class);
        job.setMapperClass(InheritanceMapper.class);
        job.setReducerClass(InheritanceReducer.class);
        job.setOutputKeyClass(Text.class);
        job.setOutputValueClass(Text.class);
        job.setInputFormatClass(WholeFileInputFormat.class);
        FileInputFormat.setInputDirRecursive(job, true);
        FileInputFormat.addInputPath(job, inputPath);
        FileOutputFormat.setOutputPath(job, outputPath);

        boolean success = job.waitForCompletion(false);
        if (!success) {
            System.err.println("Задание MapReduce завершилось с ошибкой");
            System.exit(1);
        }

        printResult(fs, outputPath);

        double elapsedSeconds = (System.nanoTime() - startNanos) / 1_000_000_000.0;
        System.err.printf(Locale.ROOT, "Время выполнения: %.3f с%n", elapsedSeconds);
    }

    private static void printResult(FileSystem fs, Path outputPath) throws IOException {
        FileStatus[] parts = fs.listStatus(outputPath, p -> p.getName().startsWith("part-"));
        Arrays.sort(parts, (a, b) -> a.getPath().getName().compareTo(b.getPath().getName()));

        int parentCount = 0;
        int totalChildren = 0;

        for (FileStatus part : parts) {
            try (FSDataInputStream in = fs.open(part.getPath());
                 BufferedReader reader = new BufferedReader(
                         new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    int tab = line.indexOf('\t');
                    if (tab < 0) {
                        continue;
                    }
                    String parent = line.substring(0, tab);
                    String children = line.substring(tab + 1);
                    System.out.println(parent + " <- " + children);
                    parentCount++;
                    if (!children.isEmpty()) {
                        totalChildren += children.split(", ").length;
                    }
                }
            }
        }

        System.out.println("Всего родителей: " + parentCount);
        System.out.println("Всего детей: " + totalChildren);
    }

    public static class InheritanceMapper extends Mapper<NullWritable, Text, Text, Text> {

        private final Text parentKey = new Text();
        private final Text childValue = new Text();

        @Override
        protected void map(NullWritable key, Text value, Context context)
                throws IOException, InterruptedException {
            String text = removeComments(value.toString());
            text = removeGenerics(text);

            Matcher m = DECLARATION.matcher(text);
            while (m.find()) {
                String child = m.group(2);
                emitParents(context, child, m.group(3));
                emitParents(context, child, m.group(4));
            }
        }

        private void emitParents(Context context, String child, String parentsText)
                throws IOException, InterruptedException {
            if (parentsText == null) {
                return;
            }
            for (String part : parentsText.split(",")) {
                String parent = part.trim();
                if (parent.isEmpty()) {
                    continue;
                }
                parent = parent.substring(parent.lastIndexOf('.') + 1);
                parentKey.set(parent);
                childValue.set(child);
                context.write(parentKey, childValue);
            }
        }
    }

    public static class InheritanceReducer extends Reducer<Text, Text, Text, Text> {

        private final Text result = new Text();

        @Override
        protected void reduce(Text key, Iterable<Text> values, Context context)
                throws IOException, InterruptedException {
            TreeSet<String> children = new TreeSet<>();
            for (Text value : values) {
                children.add(value.toString());
            }
            result.set(String.join(", ", children));
            context.write(key, result);
        }
    }

    /**
     * Читает каждый файл целиком, чтобы корректно обрабатывать объявления
     * классов и интерфейсов, разнесённые на несколько строк.
     */
    public static class WholeFileInputFormat extends FileInputFormat<NullWritable, Text> {

        @Override
        protected List<FileStatus> listStatus(JobContext job) throws IOException {
            return super.listStatus(job).stream()
                    .filter(file -> file.getPath().getName().endsWith(".java"))
                    .toList();
        }

        @Override
        protected boolean isSplitable(JobContext context, Path filename) {
            return false;
        }

        @Override
        public RecordReader<NullWritable, Text> createRecordReader(InputSplit split,
                                                                   TaskAttemptContext context) {
            return new WholeFileRecordReader();
        }
    }

    private static class WholeFileRecordReader extends RecordReader<NullWritable, Text> {

        private FileSplit split;
        private Configuration conf;
        private final Text value = new Text();
        private boolean processed;

        @Override
        public void initialize(InputSplit split, TaskAttemptContext context) {
            this.split = (FileSplit) split;
            this.conf = context.getConfiguration();
        }

        @Override
        public boolean nextKeyValue() throws IOException {
            if (processed) {
                return false;
            }
            Path file = split.getPath();
            FileSystem fs = file.getFileSystem(conf);
            try (FSDataInputStream in = fs.open(file)) {
                value.set(in.readAllBytes());
            }
            processed = true;
            return true;
        }

        @Override
        public NullWritable getCurrentKey() {
            return NullWritable.get();
        }

        @Override
        public Text getCurrentValue() {
            return value;
        }

        @Override
        public float getProgress() {
            return processed ? 1.0f : 0.0f;
        }

        @Override
        public void close() {
        }
    }

    private static String removeComments(String text) {
        return text.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//.*", "");
    }

    private static String removeGenerics(String text) {
        String previous;
        do {
            previous = text;
            text = text.replaceAll("<[^<>]*>", "");
        } while (!text.equals(previous));
        return text;
    }
}
