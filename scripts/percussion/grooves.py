"""The A/B grooves of docs/audio/percussion: maqsum, baladi and saidi (with tabl) on the darbuka and a maqsum on
the riq, in the rhythm library's notation, rendered by two builds of perc_render (v0.1.12's engine and this
tree's). usage: grooves.py <old perc_render> <new perc_render> <asset dir> <out dir>"""
import subprocess, sys, os
OLD, NEW, A, OUT = sys.argv[1:5]
DARB=dict(D=(84,1.0),d=(84,.55),T=(85,.8),t=(85,.55),K=(86,.8),k=(86,.55),**{',':(86,.3)},S=(87,.8),s=(87,.55),P=(108,.8),R=(107,.8))
RIQ=dict(D=(96,1.0),d=(96,.55),T=(97,.8),t=(97,.55),K=(88,.8),k=(88,.55),**{',':(88,.3)},S=(97,.8))
TABL=dict(D=(112,1.0),T=(113,.8))
def notes(bars, m, start=0):
    out=[]; step=240
    for b,seq in enumerate(bars):
        s=seq.replace(' ','')
        for i,ch in enumerate(s):
            if ch in m: n,v=m[ch]; out.append(f"{n}:{start+(b*16+i)*step}:{int(step*0.9)}:{v}")
    return out
G={
 "maqsum": (100, notes(["D.T.k.T.D.k.T.tk","D.T.k.T.D.k.T.tk","D.S.tkS.D.tkS.tk","D.TkTkTkS.S.SkT."], DARB)),
 "baladi": (96, notes(["D.D.tkT.D.tkT.tk","DkD.tktkD.tkT.tk","D.D.tkT.D.tkT.tk","D.D.tkT.DkTkTkS."], DARB)),
 "saidi": (104, notes(["D.T.tkD.D.tkT.tk","D.T.tkD.D.tkT.tk","DkS.kkDDD.tkS.tk","D.T.tkD.D.TkR..."], DARB)
                 + notes(["D.T...D.D...T.T."]*4, TABL)),
 "riq": (100, notes(["D.T.k,T,D,k,T,k,","D.T.k,T,D,k,T,k,","D.T.k,T,D,k,T,k,","D.TkTkTkD.T.TkTk"], RIQ)),
}
for name,(tempo,ns) in G.items():
    for side,tool in (("before",OLD),("after",NEW)):
        env=dict(os.environ, REV="1", MASTER="1")
        subprocess.run([tool, f"{OUT}/{name}-{side}.wav", "0.875", "0", A, str(tempo), " ".join(ns)], env=env, check=True, stdout=subprocess.DEVNULL)
print("ok")
