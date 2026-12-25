#!/usr/bin/env python3
"""Makes the built-in Wakora tone from nothing but calculated waves and noise (needs numpy).

    python tools/tone.py tone.wav     writes one round of the tone, 16 bars or 40 s, without a seam

app/src/main/res/raw/wakora_tone.mp3 holds three rounds in a row at 320 kbit/s: Android's player pauses
for about 0.1 s whenever it repeats a file, so the file repeats itself as rarely as its size allows.

The mix is made for the small speakers of phones at full volume, measured with a phone's microphone:
- Notes between 0.9 and 1.8 kHz distort by themselves (up to 25 %): they are kept low, their octaves carry the tune.
- A strong note around 550 Hz together with one around 2.2 kHz makes additional, wrong notes: both are
  turned down, but only for the moments in which both are strong.
Averages hide this; judge a new mix beat by beat, and by what the music does not cover.
"""
import sys,wave
import numpy as np

# --- Composition ---
sr=44100; bpm=96; s16=60/bpm/4; bar=16*s16; bars=16; n=int(round(bars*bar*sr)); L=np.zeros(n); R=np.zeros(n); rng=np.random.default_rng(1)
def f(m): return 440*2**((m-69)/12)
def add(sig,t,g,pan=0):
    i=int(t*sr); idx=(i+np.arange(len(sig)))%n  # wraps around, so the loop has no seam
    np.add.at(L,idx,sig*g*np.sqrt((1-pan)/2)); np.add.at(R,idx,sig*g*np.sqrt((1+pan)/2))
def mallet(m,d=.9):
    t=np.arange(int(d*sr))/sr; q=f(m)
    u=np.exp(-(np.log2(q/1330)/.55)**2); y=(1-.5*u)*np.sin(2*np.pi*q*t)*np.exp(-t*5)+(.35+.2*u)*np.sin(2*np.pi*2*q*t)*np.exp(-t*6.5)+.16*np.sin(2*np.pi*3.93*q*t)*np.exp(-t*22)
    return y*np.minimum(t/.003,1)*np.minimum((d-t)/.05,1)
def pad(ms,d):
    t=np.arange(int(d*sr))/sr; y=sum(np.sin(2*np.pi*f(m)*t)+.5*np.sin(2*np.pi*f(m)*1.003*t)+.25*np.sin(4*np.pi*f(m)*t) for m in ms)
    return y*np.minimum(t/.4,1)*np.minimum((d-t)/.5,1)/len(ms)
def bass(m):
    t=np.arange(int(.5*sr))/sr; return (np.sin(2*np.pi*f(m)*t)+.4*np.sin(4*np.pi*f(m)*t))*np.exp(-t*6)*np.minimum(t/.004,1)*np.minimum((.5-t)/.05,1)
def shaker():
    t=np.arange(int(.05*sr))/sr; x=rng.standard_normal(len(t)); return np.diff(x,prepend=0)*np.exp(-t*90)*np.minimum(t/.004,1)
# Chords A F#m D E; the motif is a rising triad in the rhythm 3-3-2. Bars 1-4 calm, bars 5-8 rhythm.
ch=[((81,85,88),(57,61,64),45),((78,81,85),(54,57,61),42),((81,86,90),(57,62,66),50),((80,83,88),(56,59,64),40)]
for b in range(8):
    mel,p,ba=ch[b%4]; T=b*bar; two=b>=4; add(pad(p,bar+.4),T,.05 if two else .07)
    for s,k in ((0,0),(3,1),(6,2),(10,1)): add(mallet(mel[k],1.2),T+s*s16,(.30 if two else .24+.02*b),-.15+.15*k)
    if two:
        ar=[mel[0],mel[1],mel[2],mel[1]]
        for s in range(16):
            add(mallet(ar[s%4]-(0 if s%2 else 12),.5),T+s*s16,.13 if s%4 else .18,.35*(-1)**s); add(shaker(),T+s*s16,.018 if s%4==2 else .009,.2)
        for s in (0,3,6): add(mallet(mel[s//3]+12,.5),T+s*s16,.07)
        for s in (0,6,8): add(bass(ba+12),T+s*s16,.16)

def band(x,lo,hi):
    Y=np.fft.rfft(x); q=np.fft.rfftfreq(len(x),1/sr); Y*=1/(1+(lo/np.maximum(q,1))**6)*1/(1+(q/hi)**6); return np.fft.irfft(Y,len(x))
def env(d,k,a=.001):
    t=np.arange(int(d*sr))/sr; return t,np.exp(-t*k)*np.minimum(t/a,1)*np.minimum((d-t)/.01,1)
def kick():
    t,e=env(.28,13); y=np.sin(2*np.pi*(55*t+130*(1-np.exp(-t*28))/28))*e
    return y+.35*band(rng.standard_normal(len(t)),900,3000)*np.exp(-t*220)
def snare():
    t,e=env(.2,20); return .9*band(rng.standard_normal(len(t)),1300,6500)*e+.5*np.sin(2*np.pi*195*t)*np.exp(-t*28)*np.minimum(t/.001,1)
def hat(d,k):
    t,e=env(d,k); return band(rng.standard_normal(len(t)),6500,15000)*e
def tom(m):
    t,e=env(.3,11); return np.sin(2*np.pi*(f(m)*t+f(m)*.35*(1-np.exp(-t*25))/25))*e+.2*band(rng.standard_normal(len(t)),800,3000)*np.exp(-t*150)
def bell(m,d=1.1):
    return .55*bell0(m,d)
def bell0(m,d=1.1):
    t=np.arange(int(d*sr))/sr; q=f(m)
    return (np.sin(2*np.pi*q*t)*np.exp(-t*4.5)+.3*np.sin(2*np.pi*2.76*q*t)*np.exp(-t*20))*np.minimum(t/.006,1)*np.minimum((d-t)/.05,1)
SW=0
def sw(s): return s+(SW if s%2 else 0)
def fill(T):
    for i,(s,m) in enumerate(((8,57),(9,57),(10,54),(11,54),(12,50),(13,50),(14,45),(15,45))): add(tom(m+5),T+sw(s)*s16,.20+.018*i,-.4+.1*i)
    for i in range(4): add(snare(),T+sw(12+i)*s16,.10+.03*i)
# quiet hats lead from the rhythmic part into the one with drums
for b in (6,7):
    for s in range(0,16,2): add(hat(.05,90),b*bar+s*s16,.05+.02*(b-6),.3)
fill(7*bar)
# Drums and high bells: bars 9-11, and 13-14 as a shuffle
tune=[(0,2),(3,1),(6,2),(8,0),(11,1),(14,2)]
for b in (8,9,10,12,13):
    SW=.30 if b>=12 else 0  # straight up to the break, shuffled after it
    mel,p,ba=ch[b%4]; T=b*bar; hi=b>=12; add(pad(p,bar+.4),T,.05)
    for s in range(16):
        add(mallet([mel[0],mel[1],mel[2],mel[1]][s%4]-(0 if s%2 else 12),.5),T+sw(s)*s16,.10 if s%4 else .15,.35*(-1)**s)
        add(hat(.05,95),T+sw(s)*s16,(.11 if s%4==0 else .07 if s%2==0 else .045),.3)
    for s in (0,3,6,10): add(mallet(mel[{0:0,3:1,6:2,10:1}[s]],1.2),T+sw(s)*s16,.26,-.1)
    for s,k in tune: add(bell(mel[k]+12),T+sw(s)*s16,.15 if hi else .11,.25)
    if hi:
        for s,k in ((2,2),(5,0),(10,2),(13,1)): add(bell(mel[k]+(12 if k else 24),.7),T+sw(s)*s16,.07,-.45)
    for s in (0,6,8,14) if b%2 else (0,6,8): add(kick(),T+sw(s)*s16,.27)
    for s in (4,12): add(snare(),T+sw(s)*s16,.24,.05)
    for s,v in ((3,.045),(7,.07),(9,.045),(13,.05)): add(snare(),T+sw(s)*s16,v*(1 if hi else .6),.1)
    for s in range(16): add(shaker(),T+sw(s)*s16,(.05 if s%2 else .025) if hi else .02,-.35)
    if hi: add(kick(),T+sw(11)*s16,.13)
    if b%2: add(snare(),T+sw(15)*s16,.08)
    for s in (2,10): add(hat(.22,16),T+sw(s)*s16,.06,-.3)
    for s in (0,3,6,8,11,14): add(bass(ba+12),T+sw(s)*s16,.11)
for b in (8,12): add(hat(1.6,3.2),b*bar,.13 if b<15 else .09,-.2)
fill(13*bar)
# The break, bar 12: the drums play a shuffle on their own and the bells answer
SW=.30
T=11*bar; mel,p,ba=ch[3]; add(pad(p,bar+.4),T,.06)
for s,g in ((0,.30),(3,.20),(6,.26),(11,.20)): add(kick(),T+sw(s)*s16,g)
for s,g in ((2,.07),(4,.25),(5,.07),(7,.12),(9,.08),(10,.16),(12,.25),(13,.12),(14,.18),(15,.24)): add(snare(),T+sw(s)*s16,g,.05)
for s in range(16): add(hat(.05,80),T+sw(s)*s16,.12 if s%2==0 else .09,.3); add(shaker(),T+sw(s)*s16,.05 if s%2 else .025,-.35)
for s,m in ((8,59),(9,59),(11,55)): add(tom(m+3),T+sw(s)*s16,.24,-.3)
for s,k,o in ((0,0,12),(1,1,12),(2,2,12),(6,2,12),(7,1,12),(8,0,24)): add(bell(mel[k]+o,.9),T+sw(s)*s16,.17,.25 if s<5 else -.3)
for s in (0,3,6): add(mallet(mel[0]-12,.6),T+sw(s)*s16,.24)

# The ending keeps the four-bar cycle of the chords: bar 15 (D) without drum fills, bar 16 (E) already in the rhythm and sound of the beginning
SW=0; add(hat(1.4,4),14*bar,.06,-.2)
def motiv(b,g,puls0,puls1):
    mel,p,ba=ch[b%4]; T=b*bar
    for s_,k in ((0,0),(3,1),(6,2),(10,1)): add(mallet(mel[k],1.2),T+s_*s16,g,-.15+.15*k); add(mallet(mel[k]-12,1.3),T+s_*s16,g*.8,.1)
    for s_ in range(16):
        v=puls0+(puls1-puls0)*s_/16; add(shaker(),T+s_*s16,.045*v,-.35)
        if s_%2==0: add(hat(.05,90),T+s_*s16,.055*v,.3)
b=14; mel,p,ba=ch[2]; T=b*bar; add(pad(p,bar+.4),T,.06); motiv(b,.25,1,.8)
for s_ in range(16): add(mallet([mel[0],mel[1],mel[2],mel[1]][s_%4]-(0 if s_%2 else 12),.5),T+s_*s16,.11*(1-s_/24),.35*(-1)**s_)
for s_,g in ((0,.26),(6,.13),(8,.22)): add(kick(),T+s_*s16,g)
for s_,g in ((4,.18),(12,.13)): add(snare(),T+s_*s16,g)
for s_ in (0,6,8): add(bass(ba+12),T+s_*s16,.13)
b=15; mel,p,ba=ch[3]; T=b*bar; add(pad(p,bar+.5),T,.075); motiv(b,.25,.8,.35)
add(kick(),T,.20); add(kick(),T+8*s16,.12); add(bass(ba+12),T,.13); add(bass(ba+12),T+8*s16,.09)
# Three notes lead up to the first note of the next round; the pulse fades in its first bar
for s_,m,g in ((12,76,.16),(13,78,.17),(14,80,.19)): add(mallet(m,.9),T+s_*s16,g,0); add(mallet(m-12,.9),T+s_*s16,g*.7,.1)
for s_ in range(16): add(shaker(),s_*s16,.045*.35*(1-s_/16),-.35)
# Warmth: the motif also an octave lower, where small speakers stay clean
for b in range(14):
    if b==11: continue
    mel,p,ba=ch[b%4]; SW=.30 if b>=12 else 0
    for s_,k in ((0,0),(3,1),(6,2),(10,1)): add(mallet(mel[k]-12,1.3),b*bar+sw(s_)*s16,.20 if b<4 else .26,.1)
SW=0
t=np.arange(int(1.1*sr))/sr; F=lambda a:np.fft.rfft(a,n)
for ch_ in (L,R):
    ir=rng.standard_normal(len(t))*np.exp(-t*6)*.012; ir[:int(.012*sr)]=0; w=np.fft.irfft(F(ch_)*F(ir),n); ch_+=.8*w

# --- Mix ---
C=np.stack([L,R],1)
def limit(x,ceil,look=.004,rel=.12):
    # look-ahead limiter: turns the level down smoothly around peaks instead of bending the wave
    k=int(look*sr); need=np.minimum(1,ceil/np.maximum(abs(x).max(1),1e-9)); W=2*k+1
    pad=np.concatenate([need[-k:],need,need[:k]]); m=np.lib.stride_tricks.sliding_window_view(pad,W).min(1)
    a=np.exp(-1/(rel*sr)); g=np.empty(n); c=m[-sr:].min()
    for r in range(2):
        for i in range(n):
            v=m[i]; c=v if v<c else 1-(1-c)*a if 1-(1-c)*a<v else v; g[i]=c
    w=np.hanning(W); w/=w.sum(); g=np.convolve(np.concatenate([g[-k:],g,g[:k]]),w,'valid'); return x*g[:,None],g
q=np.maximum(np.fft.rfftfreq(n,1/sr),1)
def filt(x,h): return np.fft.irfft(np.fft.rfft(x,axis=0)*h[:,None],n,axis=0)
def store(x): return np.round(x*32767)/32768  # each step was rounded to 16 bits when the tone was chosen
# No lows, little of what small speakers distort, a little more warmth
mid=1/(1+(760/q)**10)/(1+(q/1800)**10); air=1/(1+(5500/q)**6)
x=filt(C,1/np.sqrt(1+(160/q)**6)*10**((-7*mid-2*air+2.5/(1+(330/q)**6)/(1+(q/690)**10))/20))*10**(1/20)
z=filt(x,1/(1+(740/q)**10)/(1+(q/1900)**8)); y,_=limit(z,.055,.006,.09); x=store(limit(x-z+y,.70)[0])
# Less from 1.9 to 3.3 kHz, and peaks there held back
band=1/(1+(1850/q)**12)/(1+(q/3300)**12); x=filt(x,10**((-4*band-1.5*np.exp(-(np.log2(q/560)/.8)**2))/20))
z=filt(x,band); y,_=limit(z,.07,.006,.09); x=store(x-z+y)
# Lows and highs strong at the same moment: both back for as long as that lasts
q=np.maximum(q,20); between=lambda a,b:1/(1+(a/q)**10)/(1+(q/b)**10)
speaker=10**(np.interp(np.log(q),np.log([300,587,659,740,831,880,988,1109,1175,1319,1480,1661,1760,2217,2637,4000,12000]),
  [-30,-17.6,-16.8,-16.5,-16.3,-15.7,-13.7,-12.3,-11.8,-10.5,-9.3,-7.4,-7.3,-3.1,-1.7,-2,-6])/20)  # how loud a phone's speaker plays each pitch, in dB
k=int(.02*sr); win=np.hanning(k); win/=win.sum()
def level(b): v=np.fft.irfft(np.fft.rfft(x.mean(1))*b*speaker,n)**2; return np.sqrt(np.maximum(np.convolve(np.r_[v[-k//2:],v,v[:k//2]],win,'same')[k//2:k//2+n],0)*2)
low,high=between(300,900),between(1700,3300); g=np.minimum(1,np.sqrt(.0002/np.maximum(level(high)*level(low),1e-12)))
W=int(.03*sr); m=np.lib.stride_tricks.sliding_window_view(np.r_[g[-W:],g,g[:W]],2*W+1).min(1); h=np.hanning(2*W+1); h/=h.sum()
g=np.convolve(np.r_[m[-W:],m,m[:W]],h,'valid'); x=x+(g[:,None]-1)*(filt(x,low)+filt(x,high))

w=wave.open(sys.argv[1],'wb'); w.setnchannels(2); w.setsampwidth(2); w.setframerate(sr)
w.writeframes((np.clip(x,-1,1)*32767).round().astype('<i2').tobytes()); w.close()
