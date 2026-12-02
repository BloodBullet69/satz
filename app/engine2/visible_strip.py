"""Local-only Windows OCR bridge for the dedicated Gboard emulator fixture."""
import argparse
import asyncio
import io
import json
from pathlib import Path
import socket
import struct
import time
from PIL import Image, ImageDraw, ImageOps
from winrt.windows.graphics.imaging import BitmapAlphaMode, BitmapPixelFormat, SoftwareBitmap
from winrt.windows.media.ocr import OcrEngine

CELLS=((110,378),(394,684),(698,968))


async def recognize(engine, image):
    output=[]
    for left,right in CELLS:
        part=image.crop((left,10,right,99)).convert("L")
        # A plain white surround removes cell borders and improves single-word detection.
        part=ImageOps.expand(part.point(lambda p: 255 if p>175 else 0),border=12,fill=255)
        bmp=SoftwareBitmap.create_copy_from_buffer(part.tobytes(),BitmapPixelFormat.GRAY8,part.width,part.height,BitmapAlphaMode.IGNORE)
        try:
            result=await engine.recognize_async(bmp)
            text=" ".join(line.text.strip() for line in result.lines).strip()
            output.append(text)
        finally:
            bmp.close()
    row=image.crop((110,10,968,99)).convert("L").point(lambda p:255 if p>175 else 0)
    draw=ImageDraw.Draw(row)
    for x in (385,691):draw.rectangle((x-110-4,0,x-110+4,89),fill=255)
    bmp=SoftwareBitmap.create_copy_from_buffer(row.tobytes(),BitmapPixelFormat.GRAY8,row.width,row.height,BitmapAlphaMode.IGNORE)
    try:
        found=[[] for _ in CELLS]
        for line in (await engine.recognize_async(bmp)).lines:
            for word in line.words:
                box=word.bounding_rect
                x=110+box.x+box.width/2
                for i,(left,right) in enumerate(CELLS):
                    if left<=x<=right:found[i].append(word.text.strip())
        for i,words in enumerate(found):
            if words and not output[i]:output[i]=" ".join(words)
    finally:
        bmp.close()
    return output


async def run(args):
    engine=OcrEngine.try_create_from_user_profile_languages()
    if engine is None:raise RuntimeError("Install a Windows OCR language pack for this local test")
    if args.image:
        im=Image.open(args.image)
        if im.height>150:im=im.crop((0,1519,1080,1629))
        print(await recognize(engine,im));return
    args.directory.mkdir(parents=True,exist_ok=True)
    index=0
    deadline=time.monotonic()+120
    while time.monotonic()<deadline:
        try:
            with socket.create_connection(("127.0.0.1",args.port),timeout=5) as conn:
                conn.settimeout(45)
                with conn.makefile("rb") as stream:
                    while True:
                        header=stream.read(4)
                        if not header:
                            if index:return
                            break
                        size=struct.unpack(">I",header)[0]
                        if size==0:return
                        if size>2_000_000:raise ValueError(size)
                        data=bytearray()
                        while len(data)<size:
                            chunk=stream.read(size-len(data))
                            if not chunk:raise EOFError("Incomplete frame")
                            data.extend(chunk)
                        image=Image.open(io.BytesIO(data))
                        words=await recognize(engine,image)
                        index+=1
                        (args.directory/f"{index:04d}.png").write_bytes(data)
                        with (args.directory/"frames.jsonl").open("a",encoding="utf-8") as log:
                            print(json.dumps({"frame":index,"words":words},ensure_ascii=False),file=log)
                        conn.sendall(("\t".join(w.replace("\t"," ").replace("\n"," ") for w in words)+"\n").encode())
        except (ConnectionError,TimeoutError):
            if index:raise
        await asyncio.sleep(.2)
    raise RuntimeError("No accessible QA socket on this emulator")


if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("--image",type=Path)
    parser.add_argument("--directory",type=Path)
    parser.add_argument("--port",type=int,default=24937)
    asyncio.run(run(parser.parse_args()))
