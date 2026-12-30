package faces;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** One lesson without the window, with the times: "--bench". tools/pytorch_bench.py does the same in PyTorch. */
final class Bench {
    private Bench() {}

    static void run(List<Face> faces, long seed) {
        long begin = System.nanoTime();
        Learner learner = new Learner(faces, seed);
        // the first steps compile the GPU code, as in the window
        for (int i = 0; i < 3; i++) {
            learner.learn();
        }
        learner.exam();
        learner.forget();
        double ready = (System.nanoTime() - begin) / 1e9;
        double before = learner.exam().score();
        double[] steps = new double[Learner.LESSON], alone = new double[Learner.LESSON];
        long start = System.nanoTime();
        for (int i = 0; i < steps.length; i++) {
            long from = System.nanoTime();
            learner.learn();
            steps[i] = (System.nanoTime() - from) / 1e6;
            alone[i] = steps[i] - learner.preparing() / 1e6;
        }
        double lesson = (System.nanoTime() - start) / 1e9;
        long from = System.nanoTime();
        double after = learner.exam().score();
        double exam = (System.nanoTime() - from) / 1e6;
        Arrays.sort(steps);
        Arrays.sort(alone);
        System.out.printf(Locale.ROOT, "jitNN on %s, seed %d: %.1f%% -> %.1f%%, lesson %.2f s, step median %.2f ms (network alone %.2f), exam %.0f ms, ready after %.1f s%n",
                Learner.device(), seed, 100 * before, 100 * after, lesson, steps[steps.length / 2], alone[alone.length / 2], exam, ready);
    }
}
