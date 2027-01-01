"""As juntas dos movimentos do boneco num corpo de gente, em 3D, para provar a contagem sem câmera (core/src/test/.../MovesTest.kt).
O boneco é cabeçudo e de pernas curtas; aqui cada mão e cada pé vai ao mesmo lugar do corpo, com ossos de medida humana.
Uso: python -I juntas.py saida.txt      Linhas: "C nome fps quadros giro" e, por quadro, x y z de cada junta em mm e a bola (ou -)."""
import sys, os, math; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np, boneco as b
IDS = [0, 7, 8, 11, 12, 13, 14, 15, 16, 19, 20, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32]
TOR, SHW, HPW, UA, FA, HD, TH, SN = .50, .18, .10, .29, .26, .09, .43, .42
def human(P, ball):
    J = b.body(P)[1]["j"]; yaw = b.Ry(P["yaw"]); go = np.array([P["go"][0], 0, P["go"][1]]) if "go" in P else np.zeros(3)
    sl, sr = J["ombro_l"], J["ombro_r"]; root = J["quadril"]; leg = (b.THIGH + b.SHIN); kl = (TH + SN) / leg; ka = (UA + FA) / (b.UARM + b.FARM)
    chest = (sl + sr) / 2; sg = P.get("shrug", (0., 0.)); R = yaw @ b.Rz(P["sway"]) @ b.Rx(P["lean"]) @ b.Ry(P["twist"]); up = R[:, 1]
    flat = chest - R @ np.array([0, sg[0], sg[1]]); pt = np.linalg.norm(flat - root); d = (flat - root) / pt
    ank = (J["tornozelo_l"] + J["tornozelo_r"]) / 2
    H = np.array([root[0] * kl, (root[1] - b.ANK) * kl + .08, root[2] * kl]); S = H + d * TOR; o = {}
    def near(q):
        """O mesmo lugar em volta do corpo: no tronco, pela altura do tronco; fora dele, pelo comprimento do braço ou da perna."""
        v = R.T @ (q - root); y, top = v[1], pt
        hy = TOR + (y - top) * ka if y > top else y * TOR / top if y > 0 else y * kl
        x = math.copysign(min(abs(v[0]), b.SHX) * SHW / b.SHX + max(0, abs(v[0]) - b.SHX) * ka, v[0])
        return H + R @ np.array([x, hy, v[2] * ka])
    Rh = yaw @ b.Rz(P["sway"] * .4 + P.get("tilt", 0.)) @ b.Ry(P["look"] + P["twist"] * .5) @ b.Rx(P["nod"] + P["lean"] * .25)
    hc = S + up * .10 + Rh[:, 1] * .12; o[0] = hc + Rh[:, 2] * .11 - Rh[:, 1] * .01; o[7] = hc + Rh[:, 0] * .08; o[8] = hc - Rh[:, 0] * .08
    for k, s, i in (("l", 1, 0), ("r", -1, 1)):
        sh = S + R @ np.array([s * SHW, sg[0] * .8, sg[1] * .8]); t = near(J["punho_" + k]); pole = J["cotovelo_" + k] - (J["ombro_" + k] + J["punho_" + k]) / 2
        el, wr = b.ik(sh, t, UA, FA, pole if np.linalg.norm(pole) > 1e-4 else np.array([0, -1., 0])); hd = b.unit(J["mao_" + k] - J["punho_" + k]) * HD
        o[11 + i], o[13 + i], o[15 + i], o[19 + i] = sh, el, wr, wr + hd
        hp = H + yaw @ b.Rx(P["lean"] * .35) @ np.array([s * HPW, 0, 0]); a = J["tornozelo_" + k]; a = np.array([a[0] * kl, (a[1] - b.ANK) * kl + .08, a[2] * kl]); pole = J["joelho_" + k] - (J["tornozelo_" + k] + hp) / 2
        kn, an = b.ik(hp, a, TH, SN, pole); foot = lambda q: an + (J[q + k] - J["tornozelo_" + k]) * .9
        o[23 + i], o[25 + i], o[27 + i], o[29 + i], o[31 + i] = hp, kn, an, foot("calcanhar_"), foot("ponta_")
    q = [near(b.place(P, x)) if x[0] == "solto" else None for x in (ball if isinstance(ball, list) else [ball])][0]
    if q is not None: y = b.place(P, ball[0] if isinstance(ball, list) else ball)[1]; q[1] = max(.12, q[1]) if y > .3 else max(.12, y)
    return {i: p + go * kl for i, p in o.items()}, None if q is None else q + go * kl
with open(sys.argv[1], "w") as f:
    for n, c in b.CLIPS.items():
        if n in b.SHOTS or n == "festa": continue
        N = round(c[1] * 24); f.write("C %s 24 %d %.3f\n" % (n, N, c[0](0.)[0]["yaw"] if "cone" not in n and n != "ziguezague" else 0.))
        for i in range(N):
            j, q = human(*c[0](i / 24)); f.write(" ".join("%d" % round(v * 1000) for k in IDS for v in j[k]) + (" -" if q is None else " %d %d %d" % tuple(round(v * 1000) for v in q)) + "\n")
