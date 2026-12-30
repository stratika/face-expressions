package faces;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class LearnerTest {
    @Test
    void learnsFromNothingAndFromCorrections() throws Exception {
        List<Face> faces = Face.load(Path.of("data/faces.zip"));
        var learned = faces.stream().filter(f -> !f.unseen()).map(f -> Arrays.hashCode(f.pixels())).collect(Collectors.toCollection(HashSet::new));
        assertTrue(faces.stream().filter(Face::unseen).noneMatch(f -> learned.contains(Arrays.hashCode(f.pixels()))), "a face is on both sides");

        Learner learner = new Learner(faces, 3);
        double before = learner.exam().score();
        while (!learner.done()) {
            learner.learn();
        }
        Learner.Exam after = learner.exam();
        System.out.printf("before %.0f%%, after %.0f%% %s%n", 100 * before, 100 * after.score(), Arrays.toString(after.share()));
        assertTrue(before < .45, "knew too much at the start: " + before);
        assertTrue(after.score() > .85, "learned too little: " + after.score());

        int wrong = 0;
        while (after.guess()[wrong] == learner.asked().get(wrong).experts()) {
            wrong++;
        }
        Face face = learner.asked().get(wrong);
        learner.correct(face, face.experts());
        assertFalse(learner.done());
        while (!learner.done()) {
            learner.learn();
        }
        Learner.Exam taught = learner.exam();
        assertEquals(after.counted() - 1, taught.counted(), "a taught face must leave the score");
        assertEquals(face.experts(), taught.guess()[wrong]);
        assertTrue(taught.score() > .8, "one correction spoiled the rest: " + taught.score());

        learner.forget();
        assertEquals(before, learner.exam().score(), 1e-9);
        assertEquals(0, learner.corrections());
    }
}
