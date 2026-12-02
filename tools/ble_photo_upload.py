#!/usr/bin/env python3
"""Send one pre-encoded 800x480 2bpp frame to EPaper-PhotoFrame over BLE NUS."""
import argparse, asyncio, struct, sys, zlib
from pathlib import Path
from bleak import BleakClient, BleakScanner
NAME="EPaper-PhotoFrame"
RX="6E400002-B5A3-F393-E0A9-E50E24DCCA9E"
TX="6E400003-B5A3-F393-E0A9-E50E24DCCA9E"
FRAME_BYTES=800*480//4
def parse_status(data):
    if len(data)!=13 or data[0]!=0x80: return None
    result,state=data[1],data[2]
    seq,received,total=struct.unpack_from("<HII",data,3)
    return {"result":result,"state":state,"sequence":seq,"received":received,"total":total}
async def wait_status(queue,predicate,timeout=12):
    async def loop():
        while True:
            item=await queue.get()
            if item is None: continue
            if item["result"]!=0: raise RuntimeError(f"device error {item['result']}: {item}")
            if predicate(item): return item
    return await asyncio.wait_for(loop(),timeout)
async def run(path,address):
    frame=Path(path).read_bytes()
    if len(frame)!=FRAME_BYTES: raise SystemExit(f"expected {FRAME_BYTES} bytes (800x480 2bpp), got {len(frame)}")
    crc=zlib.crc32(frame)&0xffffffff
    device=await (BleakScanner.find_device_by_address(address,timeout=12) if address else BleakScanner.find_device_by_name(NAME,timeout=12))
    if device is None: raise SystemExit(f"BLE device {NAME} not found; check power and advertising")
    queue=asyncio.Queue()
    def notification(_sender,data):
        status=parse_status(bytes(data))
        if status is not None: queue.put_nowait(status)
    async with BleakClient(device,timeout=30) as client:
        print(f"Connected: {device.address}; MTU={client.mtu_size}")
        await client.start_notify(TX,notification)
        rx = client.services.get_characteristic(RX)
        max_payload = min(241, rx.max_write_without_response_size - 3)
        if max_payload < 1:
            raise RuntimeError("NUS RX write limit is too small for a DATA packet")
        start=struct.pack("<BBHHBII",0x01,0x01,800,480,1,len(frame),crc)
        await client.write_gatt_char(rx,start,response=False)
        await wait_status(queue,lambda s:s["state"]==1 and s["received"]==0)
        count=(len(frame)+max_payload-1)//max_payload
        sent=0
        for seq,offset in enumerate(range(0,len(frame),max_payload)):
            chunk=frame[offset:offset+max_payload]
            await client.write_gatt_char(rx,b"\x02"+struct.pack("<H",seq)+chunk,response=False)
            sent+=len(chunk)
            if (seq+1)%8==0 or sent==len(frame):
                status=await wait_status(queue,lambda s:s["received"]==sent)
                print(f"Uploaded {sent}/{len(frame)} ({sent*100/len(frame):.1f}%) · seq {status['sequence']}/{count}")
        await client.write_gatt_char(rx,b"\x03",response=False)
        status=await wait_status(queue,lambda s:s["state"]==2,timeout=20)
        print(f"Frame accepted and CRC verified: {status}")
        print("Device will disconnect BLE and refresh the panel; wait for advertising to resume.")
async def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("frame",help="pre-encoded 96,000-byte 800x480 2bpp frame")
    parser.add_argument("--address",help="BLE address; otherwise scan by advertised name")
    args=parser.parse_args()
    await run(args.frame,args.address)
if __name__=="__main__":
    try: asyncio.run(main())
    except KeyboardInterrupt: sys.exit(130)
