package faces;

import ai.beestream.jitnn.Grad;
import ai.beestream.jitnn.JitnnConfig;
import ai.beestream.jitnn.JitnnRuntime;
import ai.beestream.jitnn.Tensor;
import ai.beestream.jitnn.nn.AvgPool2d;
import ai.beestream.jitnn.nn.BatchNorm2d;
import ai.beestream.jitnn.nn.Conv2d;
import ai.beestream.jitnn.nn.Dropout;
import ai.beestream.jitnn.nn.Flatten;
import ai.beestream.jitnn.nn.Linear;
import ai.beestream.jitnn.nn.MaxPool2d;
import ai.beestream.jitnn.nn.ReLU;
import ai.beestream.jitnn.nn.Sequential;
import ai.beestream.jitnn.nn.optim.Adam;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

/** A small network that starts from nothing and learns expressions. All calls must come from one thread, which owns the GPU. */
public final class Learner {
    static final int BATCH = 64;
    /** steps in the first lesson */
    public static final int LESSON = 600;
    /** steps learned again after a correction */
    public static final int REVISION = 60;
    private static final float RATE = 2e-3f;
    private static final int WIDTH = 24;

    /**
     * What the network thinks of the faces it has not been shown.
     *
     * @param guess one for each face asked about
     * @param right how many match the experts, among those counted
     */
    public record Exam(int step, Emotion[] guess, int right, int counted, double[] share) {
        public double score() {
            return counted == 0 ? 0 : (double) right / counted;
        }
    }

    private record Lesson(Face face, Emotion answer) {}

    private final List<Face> asked;
    private final List<List<Face>> known = new ArrayList<>();
    private final List<Lesson> corrections = new ArrayList<>();
    private final long seed;
    private Random random;
    private Sequential net;
    private Adam adam;
    private int step;
    private int until = LESSON;
    private List<Face> batch = List.of();
    private long preparing;

    public Learner(List<Face> faces, long seed) {
        libraries();
        this.seed = seed;
        asked = faces.stream().filter(Face::unseen).toList();
        for (Emotion e : Emotion.values()) {
            known.add(faces.stream().filter(f -> !f.unseen() && f.experts() == e).toList());
        }
        forget();
    }

    private static void libraries() {
        if (System.getProperty("jitnn.native") == null) {
            JitnnConfig.install(JitnnConfig.builderFromSystemProperties().set(JitnnConfig.NATIVE, "auto").build());
        }
    }

    /** Starts again with random numbers in the network; corrections are forgotten too. */
    public void forget() {
        int w = WIDTH;
        random = new Random(seed);
        net = new Sequential(
                new Conv2d(3, w, 3, 1, 1, seed + 1), new BatchNorm2d(w), new ReLU(), new MaxPool2d(2),
                new Conv2d(w, 2 * w, 3, 1, 1, seed + 2), new BatchNorm2d(2 * w), new ReLU(), new MaxPool2d(2),
                new Conv2d(2 * w, 4 * w, 3, 1, 1, seed + 3), new BatchNorm2d(4 * w), new ReLU(), new MaxPool2d(2),
                new Conv2d(4 * w, 8 * w, 3, 1, 1, seed + 4), new BatchNorm2d(8 * w), new ReLU(), new AvgPool2d(2),
                new Flatten(), new Dropout(.4f, seed + 5), new Linear(16 * 8 * w, Emotion.COUNT, seed + 6));
        net.train(true);
        adam = Adam.adamW(new ArrayList<>(net.parameters()), RATE, 1e-2f);
        corrections.clear();
        step = 0;
        until = LESSON;
        batch = List.of();
    }

    public long parameters() {
        return net.parameters().stream().mapToLong(p -> p.numel()).sum();
    }

    public List<Face> asked() {
        return asked;
    }

    public int step() {
        return step;
    }

    public boolean done() {
        return step >= until;
    }

    /** Nanoseconds the processor took to prepare the pictures of the last step; the rest of the step is the network. */
    long preparing() {
        return preparing;
    }

    /** The faces of the last step. */
    public List<Face> batch() {
        return batch;
    }

    public int corrections() {
        return corrections.size();
    }

    /** From now on the network learns this face with this answer, and the face no longer counts in the score. */
    public void correct(Face face, Emotion answer) {
        corrections.removeIf(c -> c.face == face);
        corrections.add(new Lesson(face, answer));
        until = Math.max(until, step + REVISION);
    }

    /** Learns from one batch of faces, as many of each expression. */
    public void learn() {
        long start = System.nanoTime();
        int one = 3 * Face.SEEN * Face.SEEN, n = Emotion.COUNT;
        float[] x = new float[BATCH * one], y = new float[BATCH * n];
        Face[] faces = new Face[BATCH];
        // corrections take up to a quarter of the batch, each at most twice
        int own = Math.min(BATCH / 4, 2 * corrections.size());
        for (int k = 0; k < BATCH; k++) {
            int answer = k % n;
            if (k < own) {
                Lesson c = corrections.get(corrections.size() <= own ? k % corrections.size() : random.nextInt(corrections.size()));
                faces[k] = c.face;
                answer = c.answer.ordinal();
            } else {
                List<Face> of = known.get(answer);
                faces[k] = of.get(random.nextInt(of.size()));
            }
            y[k * n + answer] = 1;
        }
        long[] seeds = random.longs(BATCH).toArray();
        IntStream.range(0, BATCH).parallel().forEach(k -> faces[k].write(x, k * one, new Random(seeds[k])));
        preparing = System.nanoTime() - start;
        // starts gently, then smaller and smaller changes
        float pace = Math.min(1, (step + 1) / 20f) * Math.max(.15f, 1 - (float) step / LESSON);
        adam.setLearningRate(RATE * pace);
        Tensor out = net.forward(Tensor.of(x, BATCH, 3, Face.SEEN, Face.SEEN));
        Tensor loss = out.softplus().sub(out.mul(Tensor.of(y, BATCH, n))).sum().mul(1f / (BATCH * n));
        loss.backward();
        adam.step();
        // jitNN works when a number is asked for; without this the work would pile up
        loss.item();
        adam.zeroGrad();
        batch = Arrays.asList(faces);
        step++;
    }

    /** Asks about every face the network has not been shown. */
    public Exam exam() {
        int one = 3 * Face.SEEN * Face.SEEN, n = Emotion.COUNT;
        Emotion[] guess = new Emotion[asked.size()];
        net.train(false);
        for (int from = 0; from < guess.length; from += BATCH) {
            float[] x = new float[BATCH * one];
            int start = from, count = Math.min(BATCH, guess.length - from);
            IntStream.range(0, count).parallel().forEach(k -> asked.get(start + k).write(x, k * one, null));
            float[] out = Grad.inference(() -> net.forward(Tensor.of(x, BATCH, 3, Face.SEEN, Face.SEEN))).toFloatArray();
            for (int k = 0; k < count; k++) {
                int best = 0;
                for (int e = 1; e < n; e++) {
                    best = out[k * n + e] > out[k * n + best] ? e : best;
                }
                guess[from + k] = Emotion.values()[best];
            }
        }
        net.train(true);
        int[] right = new int[n], all = new int[n];
        for (int i = 0; i < guess.length; i++) {
            Face f = asked.get(i);
            if (corrections.stream().noneMatch(c -> c.face == f)) {
                all[f.experts().ordinal()]++;
                right[f.experts().ordinal()] += guess[i] == f.experts() ? 1 : 0;
            }
        }
        double[] share = IntStream.range(0, n).mapToDouble(e -> all[e] == 0 ? 0 : (double) right[e] / all[e]).toArray();
        return new Exam(step, guess, Arrays.stream(right).sum(), Arrays.stream(all).sum(), share);
    }

    public static String device() {
        String gpu = JitnnRuntime.device();
        for (String line : JitnnRuntime.report().split("\n")) {
            if (line.contains("<- plans run here")) {
                gpu = line.substring(0, line.indexOf("<-")).replaceFirst("^\\s*(\\S+\\s+)?\\d+:\\d+\\s+", "").strip();
            }
        }
        return gpu + ", " + (JitnnRuntime.onMetal() ? "Metal" : JitnnRuntime.onCuda() ? "CUDA" : JitnnRuntime.backend().toString());
    }
}
