# Generates synthetic Shadow of War-shaped SAVE trees (no game data) for unit tests.
import struct, random, sys, os
out=sys.argv[1]
def chunk(tag, ver, payload):
    size=len(payload)+4
    return tag+struct.pack('<IIII',ver,size,0,size-4)+payload
def slot(rng, chunks):
    meta=bytes(rng.randrange(256) for _ in range(0x2f))
    body=b''.join(chunks)
    inner=b'SAVE'+struct.pack('<IIII',31,0x33,0,0x2f)+meta+struct.pack('<I',len(body))+body
    return struct.pack('<III',6,len(inner),0)+inner
def save(rng, gtags, slots, f08=0, gver=0x22aa):
    g=b''.join(chunk(t,v,bytes(rng.randrange(256) for _ in range(n))) for t,v,n in gtags)
    body=struct.pack('<II',gver,len(gtags))+g+struct.pack('<I',len(slots))+b''.join(slots)
    return b'SAVE'+struct.pack('<IIII',2,f08,len(body),len(body))+body
def mk(seed, nslot=3, big=False):
    rng=random.Random(seed)
    gt=[(b'GOXC',5,rng.randrange(8,200)),(b'PERF',6,rng.randrange(8,200)),(b'PICB',8,0x2f),(b'GPDC',5,rng.randrange(8,300)),(b'GMSC',5,5)]
    tags=[(b'IVGD',3),(b'ENT2',3),(b'IVMG',43),(b'WHDC',1190),(b'QSTD',23),(b'REEL',2),(b'STOR',159)]
    sl=[]
    for s in range(nslot):
        cs=[chunk(t,v,bytes(rng.choice([0,0xff,rng.randrange(256)]) for _ in range(0 if t==b'REEL' else rng.randrange(4, 4000 if big else 300)))) for t,v in tags]
        sl.append(slot(rng,cs))
    return save(rng,gt,sl)
os.makedirs(out,exist_ok=True)
for name,data in [('synthetic_small.dat',mk(1)),('synthetic_large.dat',mk(2,big=True)),('synthetic_oneslot.dat',mk(3,nslot=1))]:
    open(os.path.join(out,name),'wb').write(data)
