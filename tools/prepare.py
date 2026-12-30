"""Makes data/faces.zip, the small faces the app learns from, out of three files of EmoNet-Face Binary.

    python3 tools/prepare.py data/faces.zip data/emonet/train-0000[013]-of-00005.parquet

Needs pyarrow, numpy and Pillow. Keeps only faces where every expert asked agreed with the emotion, and at most 450 of each.
"""
import sys, site; sys.path.append(site.getusersitepackages())
import ast, io, zipfile
import numpy as np, pyarrow.parquet as pq
from PIL import Image
from concurrent.futures import ProcessPoolExecutor

SIZE, MOST = 160, 450
# number of the emotion in EmoNet-Face -> its name there, and the name in the app
KEEP = {30: ('Pleasure', 'Happy'), 1: ('Amusement', 'Happy'), 10: ('Contentment', 'Happy'), 15: ('Elation', 'Happy'),
        3: ('Astonishment', 'Surprised'), 11: ('Disappointment', 'Disappointed'), 12: ('Disgust', 'Disgusted')}

def small(data):
    out = io.BytesIO()
    Image.open(io.BytesIO(data)).convert('RGB').resize((SIZE, SIZE), Image.LANCZOS).save(out, 'JPEG', quality=88)
    return out.getvalue()

def group(job):
    source = pq.ParquetFile(job[0])
    t, wanted = source.read_row_group(job[1], columns=['emotion', 'label']).to_pydict(), []
    for k, (emotion, label) in enumerate(zip(t['emotion'], t['label'])):
        if emotion not in KEEP: continue
        theirs = KEEP[emotion][0]
        votes = [v for one in ast.literal_eval(label) for d in one.values() for name, v in d.items() if name.startswith(theirs)]
        if votes and all(votes): wanted.append(k)
    if not wanted: return []
    pictures = source.read_row_group(job[1], columns=['path']).column(0).to_pylist()
    return [(KEEP[t['emotion'][k]][1], small(pictures[k]['bytes'])) for k in wanted]

if __name__ == '__main__':
    jobs = [(p, g) for p in sys.argv[2:] for g in range(pq.ParquetFile(p).metadata.num_row_groups)]
    faces, chance = {}, np.random.default_rng(1)
    with ProcessPoolExecutor(8) as pool:
        for found in pool.map(group, jobs, chunksize=2):
            for emotion, picture in found: faces.setdefault(emotion, []).append(picture)
    chosen = [(e, all_[k]) for e, all_ in faces.items() for k in chance.permutation(len(all_))[:MOST]]
    with zipfile.ZipFile(sys.argv[1], 'w', zipfile.ZIP_STORED) as z:
        lines = []
        for i, k in enumerate(chance.permutation(len(chosen))):
            emotion, picture = chosen[k]
            z.writestr(zipfile.ZipInfo(f'{i:04d}.jpg'), picture)
            lines.append(f"{i:04d}.jpg\t{emotion}\t{'unseen' if i % 4 == 0 else 'learn'}")
        z.writestr(zipfile.ZipInfo('faces.tsv'), '\n'.join(lines) + '\n')
    print(len(chosen), 'faces', {e: min(MOST, len(a)) for e, a in faces.items()})
