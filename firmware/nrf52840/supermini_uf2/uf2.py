"""Generate and round-trip verify an application-only nRF52840 UF2."""
import argparse
import struct
from pathlib import Path

FAMILY=0xADA52840
BASES=(0x26000,0x27000)
PAYLOAD=256

def convert(raw, base):
    assert base in BASES and 256 <= len(raw) <= 16384
    sp, reset=struct.unpack_from('<II',raw)
    assert sp==0x20040000 and reset&1 and base<=reset-1<base+len(raw)
    count=(len(raw)+PAYLOAD-1)//PAYLOAD
    out=bytearray()
    for i in range(count):
        chunk=raw[i*PAYLOAD:(i+1)*PAYLOAD].ljust(PAYLOAD,b'\xff')
        out+=struct.pack('<8I',0x0A324655,0x9E5D5157,0x2000,base+i*PAYLOAD,PAYLOAD,i,count,FAMILY)
        out+=chunk+b'\0'*(476-PAYLOAD)+struct.pack('<I',0x0AB16F30)
    return bytes(out)

def verify(uf2,raw,base):
    assert len(uf2)%512==0
    n=len(uf2)//512
    data=bytearray()
    for i in range(n):
        block=uf2[i*512:(i+1)*512]
        assert struct.unpack_from('<8I',block)==(0x0A324655,0x9E5D5157,0x2000,base+i*PAYLOAD,PAYLOAD,i,n,FAMILY)
        assert struct.unpack_from('<I',block,508)[0]==0x0AB16F30
        data+=block[32:32+PAYLOAD]
    assert data[:len(raw)]==raw and all(b==255 for b in data[len(raw):])
    assert base+n*PAYLOAD<=base+16384
    print(f'PASS UF2 family=0x{FAMILY:08x}, blocks={n}, range=0x{base:05x}..0x{base+n*PAYLOAD-1:05x}, exact BIN payload')

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('bin',type=Path);p.add_argument('uf2',type=Path);p.add_argument('base',type=lambda x:int(x,0),choices=BASES);a=p.parse_args()
    raw=a.bin.read_bytes();u=convert(raw,a.base);a.uf2.write_bytes(u);verify(a.uf2.read_bytes(),raw,a.base)
