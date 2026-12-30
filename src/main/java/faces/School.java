package faces;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

/** Runs the learner on its own thread, the only one that uses the GPU, and tells the window what happened. */
final class School {
    private static final int EXAM_EVERY = 10;
    /** steps a second when slowed down */
    private static final int SLOW = 10;

    /**
     * @param seconds spent training, without the exams
     * @param history the exams so far, oldest first
     */
    record News(Learner.Exam exam, List<Learner.Exam> history, List<Face> batch, double seconds, double millis, int corrections,
            boolean running, boolean done, String device, long parameters) {}

    private final List<Face> faces;
    private final Consumer<News> listener;
    private final Consumer<Throwable> failure;
    private final ConcurrentLinkedQueue<Runnable> orders = new ConcurrentLinkedQueue<>();
    private final List<Learner.Exam> history = new ArrayList<>();
    private volatile boolean running;
    private volatile boolean slow;
    private Learner learner;
    private double seconds;
    private double millis;

    School(List<Face> faces, Consumer<News> listener, Consumer<Throwable> failure) {
        this.faces = faces;
        this.listener = listener;
        this.failure = failure;
    }

    void open() {
        Thread.ofPlatform().daemon().name("gpu").start(() -> {
            try {
                work();
            } catch (Throwable t) {
                failure.accept(t);
            }
        });
    }

    void run(boolean on) {
        order(() -> running = on);
    }

    void slow(boolean on) {
        slow = on;
    }

    void restart() {
        order(() -> {
            learner.forget();
            history.clear();
            seconds = millis = 0;
            running = false;
        });
    }

    void correct(Face face, Emotion answer) {
        order(() -> {
            learner.correct(face, answer);
            running = true;
        });
    }

    private void order(Runnable r) {
        orders.add(r);
        synchronized (orders) {
            orders.notifyAll();
        }
    }

    private void work() throws InterruptedException {
        learner = new Learner(faces, 3);
        // the first steps compile the GPU code; do that before anybody presses Start
        for (int i = 0; i < 3; i++) {
            learner.learn();
        }
        learner.exam();
        learner.forget();
        String device = Learner.device();
        long parameters = learner.parameters();
        tell(device, parameters);
        while (true) {
            boolean ordered = false;
            for (Runnable r = orders.poll(); r != null; r = orders.poll()) {
                r.run();
                ordered = true;
            }
            if (ordered) {
                tell(device, parameters);
            }
            if (!running) {
                synchronized (orders) {
                    if (orders.isEmpty()) {
                        orders.wait();
                    }
                }
                continue;
            }
            if (learner.done()) {
                running = false;
                tell(device, parameters);
                continue;
            }
            long start = System.nanoTime();
            learner.learn();
            double took = (System.nanoTime() - start) / 1e9;
            seconds += took;
            millis = millis == 0 ? took * 1e3 : .9 * millis + .1 * took * 1e3;
            if (learner.step() % EXAM_EVERY == 0) {
                tell(device, parameters);
            }
            if (slow) {
                Thread.sleep(Math.max(0, 1000 / SLOW - (System.nanoTime() - start) / 1_000_000));
            }
        }
    }

    private void tell(String device, long parameters) {
        Learner.Exam exam = learner.exam();
        if (!history.isEmpty() && history.getLast().step() == exam.step()) {
            history.removeLast();
        }
        history.add(exam);
        listener.accept(new News(exam, List.copyOf(history), learner.batch(), seconds, millis, learner.corrections(), running,
                learner.done(), device, parameters));
    }
}
