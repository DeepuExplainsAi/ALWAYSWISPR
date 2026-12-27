import subprocess as sp, wave, numpy as np
from gtts import gTTS
from faster_whisper import WhisperModel
def say(n, parts):
    fs=[]
    for i,(lang,t) in enumerate(parts):
        f=f"{n}{i}.mp3"; gTTS(t,lang=lang,tld="co.in").save(f); fs+=["-i",f]
    sp.run(["ffmpeg","-v","error","-y",*fs,"-filter_complex",f"concat=n={len(parts)}:v=0:a=1","-ar","16000",n+".wav"],check=True)
E="I think the best of this thing is that people recognize it quickly."
H="लेकिन मुझे कल बैंक जाना है और वहाँ से दूध लाना है, तुम भी साथ में चलना।"
C={"en_then_hi":[("en",E),("hi",H)],"hi_then_en":[("hi",H),("en",E)],"en_only":[("en",E+" Please send me the report by tonight.")],"hi_only":[("hi",H)],
   "names":[("hi","मैंने Wispr Flow जैसा Hinglish keyboard बनाया है, release page पर pre-release डालना।")]}
V="Words: Wispr Flow, Hinglish."
HINT="Okay, so kal ki meeting ke liye presentation ready hai. I'll send it to you tonight, theek hai? Haan, no problem."
m=WhisperModel("large-v3-turbo",device="cpu",compute_type="int8")
for n,p in C.items():
    say(n,p)
    for tag,kw in [("auto",{}),("hi",{"language":"hi"}),("auto+words",{"initial_prompt":V}),("hi+words",{"language":"hi","initial_prompt":V}),("auto+hint",{"initial_prompt":HINT}),("en",{"language":"en"})]:
        seg,info=m.transcribe(np.frombuffer(wave.open(n+".wav").readframes(10**8),np.int16).astype(np.float32)/32768,temperature=0,beam_size=5,condition_on_previous_text=True,**kw)
        print("RESULT",n,tag,info.language,"|"," ".join(s.text.strip() for s in seg),flush=True)
