from PIL import Image, ImageDraw, ImageFont
S=1024
BGc=(74,106,140); SH=(56,82,110); COVER=(30,40,52); PAGE=(236,240,244); PAGE2=(214,220,228); LN=(122,134,184)
def fg(shadow=True):
    im=Image.new("RGBA",(S,S),(0,0,0,0)); d=ImageDraw.Draw(im)
    cx,cy=S/2,S/2; w=290; top=cy-170; bot=cy+150
    if shadow:
        d.polygon([(cx+w+20,top+20),(S*1.2,top+20+S*0.7),(S*1.2,S*1.2),(cx-w-20+S*0.7,S*1.2),(cx-w-20,bot+40),(cx+w+20,bot+40)],fill=SH)
    d.rectangle([cx-w-20,top+20,cx+w+20,bot+40],fill=COVER)
    d.ellipse([cx-45,bot+15,cx+45,bot+70],fill=COVER)
    # pages with curved tops
    for side in (-1,1):
        x0,x1=(cx-w,cx-6) if side<0 else (cx+6,cx+w)
        d.rectangle([x0,top+30,x1,bot],fill=PAGE if side<0 else PAGE2)
        d.ellipse([x0,top,x1,top+60],fill=PAGE if side<0 else PAGE2)
        d.ellipse([x0,bot-30,x1,bot+30],fill=PAGE if side<0 else PAGE2)
    # left page curved lines
    for i in range(4):
        y=top+80+i*55
        d.arc([cx-w+40,y,cx-40,y+60],200,340,fill=LN,width=18)
    # right page sound waves
    ox,oy=cx+60,cy-10
    d.polygon([(ox-10,oy-28),(ox+20,oy-28),(ox+55,oy-62),(ox+55,oy+62),(ox+20,oy+28),(ox-10,oy+28)],fill=LN)
    for r in (80,125,170):
        d.arc([ox+20-r,oy-r,ox+20+r,oy+r],-48,48,fill=LN,width=20)
    return im
def icon(shape):
    base=Image.new("RGBA",(S,S),BGc+(255,)); base.alpha_composite(fg())
    m=Image.new("L",(S,S),0); d=ImageDraw.Draw(m)
    if shape=="circle": d.ellipse([0,0,S-1,S-1],fill=255)
    elif shape=="squircle": d.rounded_rectangle([0,0,S-1,S-1],int(S*0.38),fill=255)
    elif shape=="rounded": d.rounded_rectangle([0,0,S-1,S-1],int(S*0.18),fill=255)
    else: d.rounded_rectangle([0,0,S-1,S-1],S//2,fill=255); d.rectangle([S//2,S//2,S-1,S-1],fill=255)
    base.putalpha(m); return base
F2="/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"; f=ImageFont.truetype(F2,26)
out=Image.new("RGB",(1500,420),(245,245,247)); d=ImageDraw.Draw(out)
for i,(s,n) in enumerate([("circle","Round"),("squircle","Squircle"),("rounded","Rounded square"),("teardrop","Teardrop")]):
    im=icon(s).resize((260,260),Image.LANCZOS); x=70+i*350; out.paste(im,(x,50),im)
    d.text((x+130,350),n,font=f,fill=(30,30,30),anchor="mm")
out.save("icons3.png")
