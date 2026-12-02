"""Join the two Gboard strip crops per reference so the live results can be checked visually."""
import argparse
import json
from pathlib import Path
from PIL import Image,ImageDraw,ImageFont

def effort(directory, log, out):
    line=next(s for s in log.read_text(encoding="utf-8-sig").splitlines() if s.startswith("INSTRUMENTATION_RESULT: result="))
    rows=json.loads(line.split("result=",1)[1])["rows"]
    labels=[]
    for row in rows:
        labels.extend((row["word"],step) for step in range(-1,row["effort"]["word_entry_taps"]))
    out.mkdir(exist_ok=True,parents=True)
    if len(labels)!=len(list(directory.glob("*.png"))):raise ValueError("Frame alignment failed")
    font=ImageFont.truetype("arial.ttf",15)
    for start in range(0,len(labels),30):
        sheet=Image.new("RGB",(1260,15*65),"white");draw=ImageDraw.Draw(sheet)
        for n,(word,step) in enumerate(labels[start:start+30]):
            x=n%2*630;y=n//2*65
            draw.text((x+5,y),f"{word}, typed {step}"+(" (context check)" if step<0 else ""),font=font,fill="black")
            with Image.open(directory/f"{start+n+1:04d}.png") as im:
                sheet.paste(im.crop((105,8,970,99)).resize((595,44)),(x+5,y+18))
        sheet.save(out/f"page-{start//30+1}.png")


def main(directory, panel, out, damaged=False):
    out.mkdir(exist_ok=True,parents=True)
    rows=[line.split("\t") for line in panel.read_text(encoding="utf-8").splitlines()]
    font=ImageFont.truetype("arial.ttf",16)
    for start in range(0,len(rows),12):
        sheet=Image.new("RGB",(1250,12*78),"white")
        draw=ImageDraw.Draw(sheet)
        for n,row in enumerate(rows[start:start+12]):
            if damaged:
                group,_,word,prefix=row
            else:
                _,group,_,word=row
            ix=start+n
            draw.text((8,78*n+2),f"{ix+1}   {group}   {word}"+(f"    typed {prefix}" if damaged else ""),fill="black",font=font)
            for phase in range(1 if damaged else 2):
                path=directory/f"{(ix if damaged else 2*ix+phase)+1:04d}.png"
                with Image.open(path) as im:sheet.paste(im.crop((105,8,970,99)).resize((595,52)),(8+phase*620,78*n+23))
        sheet.save(out/f"page-{start//12+1}.png")
if __name__=="__main__":
    parser=argparse.ArgumentParser()
    for arg in ("directory","panel","out"):parser.add_argument(arg,type=Path)
    parser.add_argument("--damaged",action="store_true")
    parser.add_argument("--effort",action="store_true")
    args=parser.parse_args()
    if args.effort:effort(args.directory,args.panel,args.out)
    else:main(args.directory,args.panel,args.out,args.damaged)

