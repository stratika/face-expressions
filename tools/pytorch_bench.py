"""The lesson of the app in PyTorch, to compare with "--bench": same faces, network, batches, changes, optimiser and rate.

    python3 tools/pytorch_bench.py [--compile] [seed ...]

Needs torch, numpy and Pillow.
"""
import io, sys, time, zipfile
import numpy as np, torch
from PIL import Image
from torch import nn

STORED, SEEN, BATCH, LESSON, WIDTH, RATE = 96, 64, 64, 600, 24, 2e-3
NAMES = ['Happy', 'Surprised', 'Disappointed', 'Disgusted']
device = 'cuda' if torch.cuda.is_available() else 'mps' if torch.backends.mps.is_available() else 'cpu'

def load(path='data/faces.zip'):
    with zipfile.ZipFile(path) as z:
        rows = [line.split('\t') for line in z.read('faces.tsv').decode().splitlines()]
        pictures = [np.asarray(Image.open(io.BytesIO(z.read(r[0]))).convert('RGB').resize((STORED, STORED), Image.BICUBIC)) for r in rows]
    return torch.from_numpy(np.stack(pictures).astype('f4').transpose(0, 3, 1, 2).copy()).to(device), np.array([NAMES.index(r[1]) for r in rows]), np.array([r[2] == 'unseen' for r in rows])

def view(pictures, change=None):
    """The faces as the network sees them, made on the GPU; moved, resized, mirrored and relit when a random generator is given."""
    n = len(pictures)
    size, dx, dy, flip, contrast, light = np.ones(n), np.zeros(n), np.zeros(n), np.ones(n), np.ones(n), np.zeros(n)
    if change is not None:
        size, dx, dy = .82 + .2 * change.random(n), (change.random(n) - .5) * .24, (change.random(n) - .5) * .24
        flip, contrast, light = np.where(change.random(n) < .5, -1, 1), .75 + .5 * change.random(n), change.normal(0, .12, n)
    zero = np.zeros(n)
    how = np.stack([size * flip, zero, dx, zero, size, dy, contrast, light], 1).astype('f4')
    how = torch.from_numpy(how).to(device)
    grid = nn.functional.affine_grid(how[:, :6].view(n, 2, 3), (n, 3, SEEN, SEEN), align_corners=False)
    out = nn.functional.grid_sample(pictures, grid, mode='bilinear', padding_mode='border', align_corners=False)
    return (out / 255 - .45) / .25 * how[:, 6].view(n, 1, 1, 1) + how[:, 7].view(n, 1, 1, 1)

def network():
    layers, last = [], 3
    for k, w in enumerate([WIDTH, 2 * WIDTH, 4 * WIDTH, 8 * WIDTH]):
        layers += [nn.Conv2d(last, w, 3, 1, 1), nn.BatchNorm2d(w), nn.ReLU(), nn.MaxPool2d(2) if k < 3 else nn.AvgPool2d(2)]
        last = w
    return nn.Sequential(*layers, nn.Flatten(), nn.Dropout(.4), nn.Linear(16 * last, len(NAMES)))

class Learner:
    def __init__(self, data, seed, compiled):
        self.pictures, self.answers, unseen = data
        self.asked = np.where(unseen)[0]
        self.known = [np.where(~unseen & (self.answers == e))[0] for e in range(len(NAMES))]
        self.random = np.random.default_rng(seed)
        torch.manual_seed(seed)
        self.net = network().to(device).train()
        self.run = torch.compile(self.net) if compiled else self.net
        self.adam = torch.optim.AdamW(self.net.parameters(), lr=RATE, weight_decay=1e-2)
        self.step = 0

    def learn(self):
        n = len(NAMES)
        answers = np.arange(BATCH) % n
        faces = [self.known[a][self.random.integers(len(self.known[a]))] for a in answers]
        x, y = view(self.pictures[torch.as_tensor(np.array(faces), device=device)], self.random), torch.eye(n)[answers]
        self.train(x, y)

    def train(self, x, y):
        for g in self.adam.param_groups:
            g['lr'] = RATE * min(1, (self.step + 1) / 20) * max(.15, 1 - self.step / LESSON)
        loss = nn.functional.binary_cross_entropy_with_logits(self.run(x.to(device)), y.to(device))
        loss.backward()
        self.adam.step()
        loss.item()
        self.adam.zero_grad()
        self.step += 1

    def exam(self):
        self.net.eval()
        with torch.inference_mode():
            guess = np.concatenate([self.net(view(self.pictures[torch.as_tensor(self.asked[i:i + BATCH], device=device)])).argmax(1).cpu().numpy()
                                    for i in range(0, len(self.asked), BATCH)])
        self.net.train()
        return 100 * (guess == self.answers[self.asked]).mean()

if __name__ == '__main__':
    compiled = '--compile' in sys.argv
    data = load()
    name = torch.cuda.get_device_name() if device == 'cuda' else device
    for seed in [int(a) for a in sys.argv[1:] if a != '--compile'] or [3]:
        begin = time.perf_counter()
        warm = Learner(data, seed, compiled)
        for _ in range(3): warm.learn()
        warm.exam()
        learner = warm if compiled else Learner(data, seed, compiled)
        ready, before, steps = time.perf_counter() - begin, learner.exam(), []
        start = time.perf_counter()
        while learner.step < LESSON:
            at = time.perf_counter(); learner.learn()
            steps.append(1e3 * (time.perf_counter() - at))
        lesson, at = time.perf_counter() - start, time.perf_counter()
        after = learner.exam()
        exam = 1e3 * (time.perf_counter() - at)
        # the network alone: one batch from the processor's memory, again and again
        x, y, alone = torch.randn(BATCH, 3, SEEN, SEEN), torch.eye(len(NAMES))[np.arange(BATCH) % len(NAMES)], []
        for _ in range(200):
            at = time.perf_counter(); learner.train(x, y); alone.append(1e3 * (time.perf_counter() - at))
        print(f"PyTorch {torch.__version__}{' compiled' if compiled else ''} on {name}, seed {seed}: {before:.1f}% -> {after:.1f}%, lesson {lesson:.2f} s, "
              f"step median {np.median(steps):.2f} ms (network alone {np.median(alone):.2f}), exam {exam:.0f} ms, ready after {ready:.1f} s", flush=True)
