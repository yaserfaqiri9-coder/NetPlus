"""Measure native vs reference edges and small private-data masks in the 580 x 953 frame."""

import numpy as np
from scipy import ndimage

SURFACES = [(243,245,249),(246,246,246),(0,44,187),(51,86,201),(229,233,248),(255,255,255)]
# The mask covers differing ink in these small value areas only. Reference and render stay intact.
PRIVATE_VALUES = {
    2039:[("email",30,222,516,50)],2040:[("email",30,222,516,50)],
    2044:[("subscriber number",30,178,224,47)],2045:[("subscriber number",30,178,224,47)],
    2046:[("subscriber number",30,178,224,47)],2057:[("account name",448,164,102,37)],
    2050:[("account name",350,4,162,23)],2064:[("account name",350,4,162,23)]
}
def xywh(obj):
    y,x=obj
    return [x.start,y.start,x.stop-x.start,y.stop-y.start]

def flat_boxes(image,color):
    mask=np.all(image==color,axis=2)
    labels,_=ndimage.label(mask)
    return [xywh(obj) for obj in ndimage.find_objects(labels) if obj and
            obj[0].stop-obj[0].start>=8 and obj[1].stop-obj[1].start>=8]

def edge_report(reference,render):
    pairs=[]
    for color in SURFACES:
        expected=flat_boxes(reference,color)
        actual=flat_boxes(render,color)
        for x,y,w,h in expected:
            if w*h<1100 or (w>=578 and h>=950):continue
            candidates=[]
            for bx,by,bw,bh in actual:
                if abs(bx-x)>40 or abs(by-y)>80 or abs(bw-w)>max(w*.15,8) or abs(bh-h)>max(h*.2,8):continue
                shifts=[bx-x,by-y,bx+bw-x-w,by+bh-y-h]
                candidates.append((sum(abs(t) for t in shifts),[bx,by,bw,bh],shifts))
            pair=min(candidates) if candidates else None
            pairs.append(dict(rgb=color,reference=[x,y,w,h],render=pair[1] if pair else None,
                              delta_ltrb=pair[2] if pair else None))
    return pairs

def masked_comparison(ident,reference,render,diff):
    mask=np.zeros(diff.shape,dtype=bool)
    for reason,x,y,w,h in PRIVATE_VALUES.get(ident,[]):
        for image in [reference,render]:
            q=image[y:y+h,x:x+w].astype(int)
            ink=(q[:,:,2]-q[:,:,0]>27)&(q[:,:,0]<190)
            mask[y:y+h,x:x+w]|=ink
    return int(np.count_nonzero(diff & ~mask)),mask

def details(ident):
    """Child boxes under major component windows. Coordinates are reference-frame pixels."""
    items=[]
    def add(name,x,y,w,h,asset=None):
        items.append((name,x,y,w,h,asset))
    if ident in (2042,2043,2053):
        if ident!=2053:add("international illustration",472,100,64,64,"af_international")
        rows={2042:[],2043:[(256,["iran","iran","bill"]),(498,["afghanistan","afghanistan"]),(764,["pubg","imo","emblem"])],
              2053:[(164,["pubg","imo","emblem"]),(454,["imo_phone","imo_id","hapi","hapi_tr"]),(671,["turkcell","turktelekom","vodafone","turkey"])]}
        for y,assets in rows[ident]:
            for x,asset in zip([437,302,167,32],assets):
                add("tile "+asset,x,y,111,111);add(asset,x+26,y+26,60,60,"af_"+asset)
                add("caption "+asset,x-5,y+119,121,min(66,953-y-119))
    if ident in range(2044,2048):
        for i,x in enumerate([462,353,243,134,24]):add("carrier "+str(i),x,80,94,62,"af_operator_"+str(i))
    if ident in (2048,2049):
        for j in range(6):
            y=124+159*j
            add("offer heading",40,y+16,500,min(30,953-y-16),"af_roshan_round")
            for index,label in enumerate(["buy","sale"]):
                pos=y+54+37*index
                if pos<953:add(label,40,pos,500,min(36,953-pos),"af_"+("buy" if index==0 else "sell"))
    if ident in (2050,2051,2052,2064):
        for i,x in enumerate([500,428,356,284,197,125,53]):add("story "+str(i),x,310,64,64,("af_story_" if ident==2064 else "af_report_story_")+str(i))
        for j in range(6):
            y=(475 if ident==2064 else 533)+(122 if j>=3 else 0)
            add("home tile "+str(j),[389,207,24][j%3],y,[167,166,167][j%3],130 if j>=3 else 106)
        for i,x in enumerate([440,266,91]):add("balance shortcut "+str(i),x,194,48,48)
    if ident in (2050,2051,2052,2053,2054,2055,2064):
        active={2053:152,2054:88,2055:24}.get(ident,216)
        add("active navigation pill",active,879,340,48)
    if ident==2051:
        for i,y in enumerate([303,383,463,543,623]):add("report row "+str(i),67,y,446,64,"af_report_"+str(i))
    if ident in (2047,2049):
        for x in ([67,302] if ident==2047 else [79,300]):add("modal choice",x,440 if ident==2047 else 503,211 if ident==2047 else 201,64 if ident==2047 else 48)
    if ident==2052:
        add("PIN field",75,426,430,59,"af_eye");add("cancel",75,501,207,42);add("confirm",298,501,207,42)
    if ident==2061:
        for n,y,h in [("customer picker",383,42),("name",449,54),("contact",519,54)]:add(n,67,y,446,h)
        add("create",209,589,162,42)
    if ident==2063:
        add("customer search",67,208,446,56);add("empty illustration",204,363,172,141,"af_empty_customers")
    if ident==2065:
        add("wallet illustration",186,535,208,170,"af_empty_wallet");add("charge",298,222,242,74,"af_charge_icon");add("exchange",40,222,242,74,"af_exchange_icon")
    if ident in (2058,2059):
        for x in (16,508):add("step amount",x,223,56,56, None)
        add("amount field",88,222,404,58)
    return items

