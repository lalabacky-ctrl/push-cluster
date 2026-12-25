import subprocess,numpy as np,wave
Y="{\\c&H00E5FF&}";W="{\\c&HFFFFFF&}";X=.35
# a,b,speed,hold,cropx,chip,line1,line2
S=[
(29.0,31.2,.8,1.8,190,None,"Tự gán việc cho nút vô lăng","bằng app AutoKey"),
(7.1,10.3,.75,.6,130,"CÁCH CÀI","Chạm vào ô số lần bấm","→ chọn app muốn mở"),
(127.0,130.8,.85,.8,280,"1/6  •  GEELY × 1","Bấm nút GEELY 1 lần","→ Về màn hình chính"),
(33.35,37.35,.8,2.2,300,"2/6  •  GEELY × 2","Bấm nút GEELY 2 lần","→ Bật camera 360"),
(122.95,127.5,.85,1.5,280,"3/6  •  GEELY × 3","Bấm nút GEELY 3 lần","→ Mở VietMap Live"),
(86.3,89.05,.75,2.4,290,"4/6  •  MODE × 2","Bấm nút MODE 2 lần","→ Mở YouTube"),
(117.2,122.2,.9,1.6,300,"5/6  •  MODE × 3","Bấm nút MODE 3 lần","→ Mở Google Maps"),
(21.9,26.0,.8,1.2,300,"6/6  •  GIỮ MODE","Nhấn giữ nút MODE","→ Quay về app trước đó"),
(114.7,115.8,.5,6.0,250,"TABLE",None,None),
]
f=lambda t:f"0:{int(t//60):02d}:{t%60:05.2f}"
ev=[];fc=[];t=0;cuts=[];ds=[]
pop="{\\fad(200,150)}"
for i,(a,b,sp,h,x,chip,l1,l2) in enumerate(S):
    n=round(((b-a)/sp+h)*30);d=n/30;ds.append(d);cuts.append(t)
    fc.append(f"[0:v]trim={a}:{b},setpts=(PTS-STARTPTS)/{sp},fps=30,tpad=stop_mode=clone:stop_duration={h+1},trim=end_frame={n},setpts=PTS-STARTPTS,crop=900:720:{x}:0,setsar=1,settb=1/30[v{i}]")
    s=t+(X/2 if i else 0);e=t+d-X/2
    if chip=="TABLE": tab=(s,e)
    else:
        if chip: ev.append(("Chip",s,e,pop+chip))
        ev.append(("Sub",s,e,pop+l1+"\\N"+Y+l2))
    t+=d-X
T=t+X;h1=cuts[1]+X/2
ev+=[("Big",0,h1,"COOLRAY 2026"),("Hook",0,h1,"2 NÚT VÔ LĂNG\\N"+Y+"GÁN ĐƯỢC 7 VIỆC"),("Top",h1,tab[0],"COOLRAY 2026")]
s,e=tab;e=T
ev+=[("Chip",s,e,pop+"CHỤP LẠI BẢNG NÀY"),("Sub",s,e,pop+"{\\an8\\pos(540,1500)}Xe bạn đang gán nút gì?\\N"+Y+"Comment nha!")]
def row(y,l,r):
    ev.append(("Row",s,e,pop+f"{{\\pos(110,{y})}}{Y}{l}"));ev.append(("Row",s,e,pop+f"{{\\pos(480,{y})}}{r}"))
rows=[("GEELY × 1","Màn hình chính"),("GEELY × 2","Camera 360"),("GEELY × 3","VietMap Live"),("MODE × 1","Đổi nguồn nhạc"),("MODE × 2","YouTube"),("MODE × 3","Google Maps"),("GIỮ MODE","Về app trước")]
for k,(l,r) in enumerate(rows): row(560+k*122,l,r)
st=lambda n,sz,c,bs,ol,al,mv,oc="&H00000000":f"Style: {n},Inter ExtraBold,{sz},{c},{c},{oc},&H80000000,-1,0,0,0,100,100,0,0,{bs},{ol},0,{al},50,50,{mv},1\n"
open("s2.ass","w").write("[Script Info]\nScriptType: v4.00+\nPlayResX: 1080\nPlayResY: 1920\n[V4+ Styles]\nFormat: Name,Fontname,Fontsize,PrimaryColour,SecondaryColour,OutlineColour,BackColour,Bold,Italic,Underline,StrikeOut,ScaleX,ScaleY,Spacing,Angle,BorderStyle,Outline,Shadow,Alignment,MarginL,MarginR,MarginV,Encoding\n"
+st("Sub",74,"&H00FFFFFF",1,7,8,1370)+st("Chip",70,"&H00101010",3,18,8,300,"&H0000E5FF")+st("Top",46,"&H00FFFFFF",1,4,8,190)+st("Big",58,"&H00101010",3,14,8,140,"&H0000E5FF")+st("Hook",88,"&H00FFFFFF",1,8,8,232)+st("Row",60,"&H00FFFFFF",1,4,4,0)
+"[Events]\nFormat: Layer,Start,End,Style,Name,MarginL,MarginR,MarginV,Effect,Text\n"+"".join(f"Dialogue: 0,{f(a)},{f(b)},{n},,0,0,0,,{x}\n" for n,a,b,x in ev))
# calm original beat, 84 bpm
sr=44100;N=int(T*sr);m=np.zeros(N+sr*4);r=np.random.default_rng(1);bt=60/84
def add(t0,s,g):
    k=int(t0*sr)
    if 0<=k<N: s=s[:len(m)-k];m[k:k+len(s)]+=g*s
tt=lambda d:np.arange(int(d*sr))/sr
x=tt(.35);kick=np.sin(2*np.pi*(45*x+7*(1-np.exp(-x*28))))*np.exp(-x*10)
x=tt(.2);clap=np.diff(r.normal(size=len(x)+1))*np.exp(-x*28)
def note(hz,d,dec):
    x=tt(d);return sum(np.sin(2*np.pi*hz*k*x)/k**2 for k in(1,2,3))*np.exp(-x*dec)*np.minimum(1,x*100)
ch=[[53,57,60,64],[52,55,59,62],[50,53,57,60],[48,52,55,59]];hz=lambda n:440*2**((n-69)/12)
b=0
while b*bt<T:
    c=ch[int(b//4)%4];p=b*bt
    add(p,kick,.5) if b%2==0 else add(p,clap,.06)
    if b%2==0: add(p,note(hz(c[0]-12),1.2,2),.25)
    for q in(0,.5): add(p+q*bt,note(hz(c[int(b*2+q*2)%4]+12),.8,5),.09)
    if b%4==0:
        for n in c: add(p,note(hz(n),4*bt,.7),.06)
    b+=1
m=np.tanh(m[:N]);m*=.7/abs(m).max();k=int(1.5*sr);m[-k:]*=np.linspace(1,0,k)
w=wave.open("beat2.wav","wb");w.setparams((1,2,sr,0,"NONE",""));w.writeframes((m*32767).astype("<i2").tobytes());w.close()
p="v0"
for i in range(1,len(S)):
    fc.append(f"[{p}][v{i}]xfade=transition=fade:duration={X}:offset={cuts[i]:.4f}[x{i}]");p=f"x{i}"
fc.append(f"[{p}]eq=gamma=1.22:contrast=1.06:saturation=1.12,split[p][q]")
fc.append("[q]crop=405:720,scale=135:240,gblur=8,eq=brightness=-0.12,scale=1080:1920[bg];[p]scale=1080:864:flags=lanczos,unsharp=5:5:0.5[fg];"
f"[bg][fg]overlay=0:460,drawbox=60:480:960:940:black@0.82:fill:enable='gte(t,{tab[0]:.2f})',ass=s2.ass,format=yuv420p[o]")
print(T,[round(c,2) for c in cuts])
subprocess.run(["ffmpeg","-v","error","-y","-i","in.mp4","-i","beat2.wav","-filter_complex",";".join(fc),"-map","[o]","-map","1:a","-c:v","libx264","-preset","veryfast","-crf","19","-c:a","aac","-b:a","160k","-af","loudnorm=I=-17:TP=-1.5","-ar","44100","-movflags","+faststart","-t",str(T),"v2.mp4"],check=True)
