# Face Expressions

Watch a neural network learn, from nothing, to tell what expression a face shows. It trains on your GPU while you look, in Java, with [jitNN](https://github.com/beestream-ai/jitNN) on [TornadoVM](https://www.tornadovm.org).

![The app after ten seconds of training](docs/screenshot.png)

- The wall shows faces the network has **never been shown**. The colour of each frame is its guess, ✓ or ✗ says whether the experts agree.
- **Start training** starts the lesson: 600 steps, about 10 seconds on an Apple M4 Pro and 5 on an RTX 5080 Laptop. The score goes from about 30% (chance is 25%) to between 92% and 95%.
- **Click a face** to say what it looks like. The network learns your answer at once, and that face no longer counts in the score.
- **Forget everything** puts random numbers back in the network, so you can show it again.

## Run it

Needs JBang (which fetches Java 25 if needed) or Java 25 and Maven, and a GPU that TornadoVM supports. Tried on a Mac with an M4 Pro (Metal) and on Linux with an RTX 5080 Laptop (CUDA).

```bash
jbang face-expressions@stratika/face-expressions
```

In a clone: `jbang Demo.java`, or, with Maven instead of [JBang](https://www.jbang.dev), `mvn`.

`mvn test` trains a network from nothing and checks what it learned.

## As a native program

With [GraalVM](https://www.graalvm.org) 25 as `GRAALVM_HOME`, JBang builds the app as one program with Native Image:

```bash
jbang --native face-expressions@stratika/face-expressions
```

In a copy of this repository: `jbang --native Demo.java`.

It works on macOS (Metal) and Linux (CUDA). The label at the top right says whether the app runs as a native program or on the JVM.

It does not learn faster: on the RTX 5080 Laptop a lesson took 3.4 s against 2.9 to 3.0 s on the JVM, though it was ready sooner (1.6 s against 2.6 to 2.9 s). TornadoVM still compiles the GPU code while it runs. What the program may use was recorded beforehand in `src/main/resources/META-INF/native-image`; a new kind of layer or a new part of the window has to be recorded again.

## Compared with PyTorch

`--bench` trains without the window and prints the times. `tools/pytorch_bench.py` does the same lesson in PyTorch: same faces, network, batch size, optimiser and learning rate. The random numbers differ, so the scores differ a little from start to start.

```bash
jbang Demo.java --bench 3 11 12 13
```

```bash
python3 tools/pytorch_bench.py 3 11 12 13
```

| Apple M4 Pro, 4 starts | jitNN 0.3.0 (Metal) | PyTorch 2.14.1 (MPS) |
|---|---|---|
| Right after the lesson | 91.0 to 93.8% | 86.8 to 94.9% |
| Lesson of 600 steps | 8.2 to 8.4 s | 8.5 to 8.9 s |
| One step | 13.4 to 13.6 ms | 14.1 to 14.7 ms |
| of which the network alone | 13.1 to 13.2 ms | 12.5 to 13.0 ms |

On the Mac they are about equal. PyTorch's network is a little faster; preparing the pictures costs it more, on the GPU, than jitNN's app needs on the processor. `torch.compile` made it slower here (28.5 s a lesson).

| NVIDIA RTX 4090, 4 starts | jitNN 0.3.0 (CUDA) | PyTorch 2.14.1 (CUDA 13.0) | PyTorch, `torch.compile`, 2 starts |
|---|---|---|---|
| Right after the lesson | 90.7 to 93.3% | 88.8 to 94.4% | 94.9% |
| Lesson of 600 steps | 2.4 s | 1.3 s | 1.1 s |
| One step | 3.5 ms | 2.1 ms | 1.8 ms |
| of which the network alone | 2.6 ms | 2.1 ms | 1.7 ms |

On the RTX 4090 PyTorch needs about half the time. Part of the difference is that the app prepares its pictures on the processor (about 0.9 ms a step) and the PyTorch version on the GPU; PyTorch's network is also about 20% faster. `torch.compile` needed about 9 s to get ready the first time, which is not in the table. The network is small and does not keep such a GPU busy, so a larger one may compare differently.

## How it works

| Part | What it does |
|---|---|
| `Face` | reads the pictures, and moves, mirrors and relights them a little for training |
| `Bench` | one lesson without the window, with the times |
| `Learner` | the network (four convolution layers, 231,748 numbers), its training and its exams, with jitNN |
| `School` | runs the learner on the one thread that uses the GPU |
| `Window` | the wall, the curve and the buttons |

### Which faces are for what

Of the 1,423 faces, 1,067 are for learning and 356 for the exam; no picture is in both.

| Expression | Learning | Exam | Total |
|---|---|---|---|
| Happy | 335 | 115 | 450 |
| Disappointed | 317 | 116 | 433 |
| Surprised | 280 | 90 | 370 |
| Disgusted | 135 | 35 | 170 |
| **Total** | **1,067** | **356** | **1,423** |

- **Learning:** each of the 600 steps uses 64 faces, 16 of each expression: 38,400 looks, about 36 for each face on average. Every time the picture is moved, resized, mirrored and relit a little.
- **Exam:** the score is the share of the exam faces that the network guesses right. With only 35 disgusted faces, each of them changes that expression's score by almost 3 points.
- **The wall** shows 40 of the exam faces at a time; "Show other faces" shows the next ones. The score is about all of them, not only those on the wall.
- **"Learned from last"** shows faces for learning, from the latest step.
- **A face you teach** stays on the wall, but from then on it is for learning and no longer counts in the score.

## What it does not do

- It learns the expression a face **shows**, not what a person feels.
- It knows four expressions: happy, surprised, disappointed and disgusted. They were chosen because they look different and the experts agree on them. With afraid and confused in their place it reached about 75%. Angry is missing because the experts agreed on only 53 of the 500 "angry" pictures.
- Disgusted is the hardest (about 85% right), and has the fewest pictures (170).
- It looks mostly at the face, but not only: with the middle of the picture hidden it still reached 61%, so hands and surroundings help.
- The faces are computer-made, mostly dramatic close-ups. Expect worse results on ordinary photos; that was not tested.
- It is a demo of training at runtime. Do not use it to judge people. The makers of the faces rule out use at work, in schools, for surveillance or in hiring.

## About the faces

- The makers of EmoNet-Face say that all of them are computer-made. A chance likeness to somebody real cannot be ruled out: open an issue, and the picture will be removed.
- All were made as adults (20 to 80 years). Men, women, ages and ethnic groups are spread fairly evenly over the four expressions, but some groups have only a few disgusted faces.
- Headscarves, turbans and other religious or traditional dress appear with every expression. The label is about the expression in one picture, never about a group.

## Faces and licenses

See [LICENSES.md](LICENSES.md). To make `data/faces.zip` again, see `tools/prepare.py`.
