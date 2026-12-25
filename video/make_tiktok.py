import subprocess,numpy as np,wave
Y="{\\c&H00E5FF&}";W="{\\c&HFFFFFF&}"
H=("COOLRAY 2026",f"2 nút vô lăng, {Y}làm được 7 việc?")
# src a,b,speed,cropx,chip,[(frac,sub)]
S=[
(35.55,37.0,1,300,None,[(0,f"Chỉ {Y}2 nút{W} trên vô lăng")]),
(88.35,89.1,1,290,None,[(0,"mà mở được hết đống này?")]),
(120.15,121.4,1,300,None,[(0,"mà mở được hết đống này?")]),
(29.2,31.2,.9,190,"APP AUTOKEY",[(0,f"Nút nào làm việc gì,\\N{Y}tự gán theo ý mình")]),
(7.6,10.3,1.2,130,"CÀI ĐẶT",[(0,f"Chọn số lần bấm,\\Nrồi {Y}chọn app muốn mở")]),
(86.25,89.1,1,290,"MODE × 2",[(0,f"Bấm {Y}MODE 2 lần"),(.72,f"{Y}YouTube{W} bật lên liền")]),
(92.9,95.2,1,300,"CON LĂN",[(0,f"Nhấn con lăn:\\N{Y}phát / tạm dừng nhạc")]),
(101.0,101.8,1,(480,384,430,336),"NÚT  >",[(0,f"Bấm nút {Y}>")]),
(102.85,104.9,1,300,"NÚT  >",[(0,f"{Y}Qua bài mới{W} luôn")]),
(117.6,121.9,1.2,300,"MODE × 3",[(0,f"Bấm {Y}MODE 3 lần"),(.6,f"Mở {Y}Google Maps")]),
(123.0,127.2,1.15,280,"GEELY × 3",[(0,f"Bấm {Y}nút GEELY 3 lần"),(.4,f"{Y}VietMap Live{W} lên ngay")]),
(33.4,37.3,1.15,300,"GEELY × 2",[(0,f"Bấm {Y}nút GEELY 2 lần"),(.58,f"Bật {Y}camera 360{W},\\Nkhỏi mò trên màn hình")]),
(21.9,25.5,1.1,300,"GIỮ MODE",[(0,f"{Y}Giữ nút MODE"),(.7,f"Quay về {Y}app vừa mở trước đó")]),
(127.3,129.6,1,280,"GEELY × 1",[(0,f"Bấm {Y}GEELY 1 lần"),(.32,f"Về {Y}màn hình chính")]),
(114.7,115.9,.45,250,"LƯU LẠI LÀM THEO",[(0,f"Xe bạn đang gán nút gì?\\N{Y}Comment nha!")]),
]
f=lambda t:f"0:{int(t//60):02d}:{t%60:05.2f}"
crop=lambda x:f"crop=900:720:{x}:0" if isinstance(x,int) else "crop=%d:%d:%d:%d,scale=900:720:flags=lanczos"%x
ev=[];fc=[];t=0;cuts=[];last=None
for i,(a,b,sp,x,chip,subs) in enumerate(S):
    n=round((b-a)/sp*30);d=n/30;cuts.append(t)
    fc.append(f"[0:v]trim={a}:{b+.2},setpts=(PTS-STARTPTS)/{sp},fps=30,trim=end_frame={n},setpts=PTS-STARTPTS,{crop(x)},setsar=1[v{i}]")
    if chip and i and S[i-1][4]==chip: k=max(q for q,e in enumerate(ev) if e[0]=="Chip"); ev[k]=(*ev[k][:2],t+d,ev[k][3])
    elif chip: ev.append(("Chip",t,t+d,"{\\fscx70\\fscy70\\t(0,130,\\fscx108\\fscy108)\\t(130,210,\\fscx100\\fscy100)}"+chip))
    for j,(fr,s) in enumerate(subs):
        s0=t+fr*d;s1=t+(subs[j+1][0]*d if j+1<len(subs) else d)
        if s==last: ev[-1]=(ev[-1][0],ev[-1][1],s1,ev[-1][3])
        else: ev.append(("Sub",s0,s1,"{\\fscx85\\fscy85\\t(0,110,\\fscx104\\fscy104)\\t(110,170,\\fscx100\\fscy100)}"+s))
        last=s
    t+=d
T=t;hook=cuts[3]
ev+=[("Big",0,hook,H[0]),("Hook",0,hook,"2 NÚT VÔ LĂNG\\N"+Y+"LÀM 7 VIỆC?!"),("Top",hook,T,"COOLRAY 2026")]
st=lambda n,sz,c,bs,ol,al,mv,oc="&H00000000":f"Style: {n},Inter ExtraBold,{sz},{c},{c},{oc},&H80000000,-1,0,0,0,100,100,0,0,{bs},{ol},0,{al},60,60,{mv},1\n"
open("s.ass","w").write("[Script Info]\nScriptType: v4.00+\nPlayResX: 1080\nPlayResY: 1920\nWrapStyle: 0\n[V4+ Styles]\nFormat: Name,Fontname,Fontsize,PrimaryColour,SecondaryColour,OutlineColour,BackColour,Bold,Italic,Underline,StrikeOut,ScaleX,ScaleY,Spacing,Angle,BorderStyle,Outline,Shadow,Alignment,MarginL,MarginR,MarginV,Encoding\n"
+st("Sub",78,"&H00FFFFFF",1,7,8,1370)+st("Chip",80,"&H00101010",3,18,8,290,"&H0000E5FF")+st("Top",46,"&H00FFFFFF",1,4,8,190)+st("Big",58,"&H00101010",3,14,8,140,"&H0000E5FF")+st("Hook",92,"&H00FFFFFF",1,8,8,228)
+"[Events]\nFormat: Layer,Start,End,Style,Name,MarginL,MarginR,MarginV,Effect,Text\n"+"".join(f"Dialogue: 0,{f(a)},{f(b)},{n},,0,0,0,,{x}\n" for n,a,b,x in ev))
# original beat, 112 bpm
sr=44100;N=int(T*sr);m=np.zeros(N+sr*2);r=np.random.default_rng(1);bt=60/112
def add(t0,s,g):
    k=int(t0*sr)
    if 0<=k<N: s=s[:len(m)-k];m[k:k+len(s)]+=g*s
tt=lambda d:np.arange(int(d*sr))/sr
x=tt(.35);kick=np.sin(2*np.pi*(45*x+9*(1-np.exp(-x*28))))*np.exp(-x*9)
x=tt(.2);clap=np.diff(r.normal(size=len(x)+1))*np.exp(-x*24)
x=tt(.05);hat=np.diff(r.normal(size=len(x)+1),1)*np.exp(-x*90)
def note(hz,d,dec):
    x=tt(d);return sum(np.sin(2*np.pi*hz*k*x)/k**1.6 for k in(1,2,3,4))*np.exp(-x*dec)*np.minimum(1,x*200)
ch=[[57,60,64,67],[53,57,60,64],[48,52,55,59],[55,59,62,65]];hz=lambda n:440*2**((n-69)/12)
b=0
while b*bt<T:
    c=ch[int(b//4)%4];p=b*bt
    if b*bt>=hook-.3 or b%2==0: add(p,kick,.7)
    if b%2==1: add(p,clap,.13)
    for h in(0,.5): add(p+h*bt,hat,.07 if h else .04)
    for q in(0,.75,1.5) if b%2==0 else(): add(p+q*bt,note(hz(c[0]-24),.4,5),.32)
    for q in(0,.5): add(p+q*bt,note(hz(c[int(b*2+q*2)%4]+12),.5,8),.11)
    if b%4==0:
        for n in c: add(p,note(hz(n),4*bt,.9),.045)
    b+=1
x=tt(.3);wh=np.convolve(r.normal(size=len(x)),np.ones(12)/12,"same")*np.sin(np.pi*x/.3)**2
for c in cuts[1:]: add(c-.15,wh,.45)
m=m[:N];m=np.tanh(m*.9);m*=.8/abs(m).max();k=int(.8*sr);m[-k:]*=np.linspace(1,0,k)
w=wave.open("beat.wav","wb");w.setparams((1,2,sr,0,"NONE",""));w.writeframes((m*32767).astype("<i2").tobytes());w.close()
fc.append("".join(f"[v{i}]" for i in range(len(S)))+f"concat=n={len(S)}:v=1,eq=gamma=1.22:contrast=1.06:saturation=1.12,split[p][q]")
fc.append("[q]crop=405:720,scale=270:480,gblur=16,eq=brightness=-0.12,scale=1080:1920[bg];[p]scale=1080:864:flags=lanczos,unsharp=5:5:0.5[fg];[bg][fg]overlay=0:460,ass=s.ass,format=yuv420p[o]")
print(T,[round(c,2) for c in cuts])
subprocess.run(["ffmpeg","-v","error","-y","-i","in.mp4","-i","beat.wav","-filter_complex",";".join(fc),"-map","[o]","-map","1:a","-c:v","libx264","-preset","fast","-crf","18","-c:a","aac","-b:a","192k","-af","loudnorm=I=-15:TP=-1.5","-ar","44100","-movflags","+faststart","-t",str(T),"coolray2026_tiktok.mp4"],check=True)
