#!/usr/bin/env python3
"""Generate a verified XIAO nRF52840 Sense UF2 for the full S140 7.x app slot."""
import argparse, struct
from pathlib import Path
BOARD_APP_ID=0x28860045
APP_BASE=0x27000
PAYLOAD=256
FLASH_END=0xEA000
def convert(raw,base):
 if base!=APP_BASE: raise ValueError(f"app must start at 0x{APP_BASE:05x}")
 if not 256<=len(raw)<=FLASH_END-APP_BASE: raise ValueError("application exceeds factory-exported application flash window")
 sp,reset=struct.unpack_from("<II",raw)
 if sp!=0x20040000 or not(reset&1) or not(base<=(reset&~1)<base+len(raw)): raise ValueError("invalid vector table")
 count=(len(raw)+PAYLOAD-1)//PAYLOAD;out=bytearray()
 for i in range(count):
  chunk=raw[i*PAYLOAD:(i+1)*PAYLOAD].ljust(PAYLOAD,b"\xff")
  out+=struct.pack("<8I",0x0A324655,0x9E5D5157,0x2000,base+i*PAYLOAD,PAYLOAD,i,count,BOARD_APP_ID)
  out+=chunk+b"\0"*(476-PAYLOAD)+struct.pack("<I",0x0AB16F30)
 return bytes(out)
def verify(uf2,raw,base):
 if base!=APP_BASE or len(uf2)%512: raise ValueError("wrong base or malformed UF2")
 n=len(uf2)//512;data=bytearray()
 for i in range(n):
  b=uf2[i*512:(i+1)*512];h=struct.unpack_from("<8I",b)
  exp=(0x0A324655,0x9E5D5157,0x2000,base+i*PAYLOAD,PAYLOAD,i,n,BOARD_APP_ID)
  if h!=exp or struct.unpack_from("<I",b,508)[0]!=0x0AB16F30: raise ValueError(f"bad UF2 block {i}")
  data+=b[32:32+PAYLOAD]
 if data[:len(raw)]!=raw or any(v!=255 for v in data[len(raw):]): raise ValueError("UF2 payload round-trip failed")
 if base+n*PAYLOAD>FLASH_END: raise ValueError("UF2 exceeds factory application region")
 print(f"PASS UF2: {n} blocks, 0x{base:05x}..0x{base+n*PAYLOAD-1:05x}, exact payload")
if __name__=="__main__":
 p=argparse.ArgumentParser();p.add_argument("bin",type=Path);p.add_argument("uf2",type=Path);p.add_argument("base",type=lambda x:int(x,0));a=p.parse_args()
 raw=a.bin.read_bytes();image=convert(raw,a.base);a.uf2.write_bytes(image);verify(a.uf2.read_bytes(),raw,a.base)
