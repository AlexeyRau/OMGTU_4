import akka.actor.AbstractActor;
import akka.actor.ActorRef;
import akka.actor.ActorSystem;
import akka.actor.Props;
import akka.actor.Status;
import akka.routing.RoundRobinPool;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;

public class InheritanceIndexAkka {
    private record Start(List<Path> files, ActorRef workers, ActorRef reducer) {}
    private record Analyze(Path file, ActorRef reducer) {}
    private record FileResult(List<JavaSources.Relation> relations) {}

    public static class Master extends AbstractActor {
        @Override
        public Receive createReceive() {
            return receiveBuilder()
                    .match(Start.class, start -> {
                        for (Path file : start.files()) {
                            start.workers().tell(new Analyze(file, start.reducer()), getSelf());
                        }
                    })
                    .build();
        }
    }

    public static class Worker extends AbstractActor {
        private final JavaSources sources = new JavaSources();

        @Override
        public Receive createReceive() {
            return receiveBuilder().match(Analyze.class, this::analyze).build();
        }

        private void analyze(Analyze task) {
            try {
                // Даже если связей нет, редуктор должен получить один ответ за файл.
                FileResult result = new FileResult(sources.parse(task.file()));
                task.reducer().tell(result, getSelf());
            } catch (IOException | RuntimeException e) {
                task.reducer().tell(new Status.Failure(e), getSelf());
            }
        }
    }

    public static class Reducer extends AbstractActor {
        private final Map<String, TreeSet<String>> index = new TreeMap<>();
        private final CompletableFuture<Void> done;
        private int remaining;

        public Reducer(int fileCount, CompletableFuture<Void> done) {
            this.remaining = fileCount;
            this.done = done;
        }

        @Override
        public Receive createReceive() {
            return receiveBuilder()
                    .match(FileResult.class, this::merge)
                    .match(Status.Failure.class, failure -> done.completeExceptionally(failure.cause()))
                    .build();
        }

        private void merge(FileResult result) {
            for (JavaSources.Relation relation : result.relations()) {
                index.computeIfAbsent(relation.parent(), key -> new TreeSet<>())
                        .add(relation.child());
            }
            remaining--;
            if (remaining == 0) {
                printIndex();
                done.complete(null);
            }
        }

        private void printIndex() {
            long total = 0;
            for (var entry : index.entrySet()) {
                System.out.println(entry.getKey() + " <- " + String.join(", ", entry.getValue()));
                total += entry.getValue().size();
            }
            System.out.println("Всего детей: " + total);
        }
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args.length > 0 ? args[0] : ".");
        int workerCount = args.length > 1 ? Integer.parseInt(args[1]) : 4;
        if (workerCount < 1) {
            throw new IllegalArgumentException("Число исполнителей должно быть не меньше 1");
        }

        List<Path> files = JavaSources.findFiles(root);
        if (files.isEmpty()) {
            System.out.println("Всего детей: 0");
            return;
        }

        ActorSystem system = ActorSystem.create("InheritanceIndex");
        try {
            CompletableFuture<Void> done = new CompletableFuture<>();
            ActorRef reducer = system.actorOf(
                    Props.create(Reducer.class, () -> new Reducer(files.size(), done)), "reducer");
            ActorRef workers = system.actorOf(
                    new RoundRobinPool(workerCount).props(Props.create(Worker.class)), "workers");
            ActorRef master = system.actorOf(Props.create(Master.class), "master");

            master.tell(new Start(files, workers, reducer), ActorRef.noSender());
            done.get();
        } finally {
            system.terminate();
            system.getWhenTerminated().toCompletableFuture().get();
        }
    }
}
