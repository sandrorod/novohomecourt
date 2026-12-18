"""Gera variações de cor da LP (site/lp1.html, lp2.html, lp3.html) a partir de site/index.html.
Troca as cores fixas por paletas e acrescenta degradês para dar mais tons. Rodar de novo sempre que index.html mudar.
Uso: python3 -I ferramentas/cores_lp.py"""
import os, re

SITE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "site")

# Cores da página original, agrupadas pelo papel que têm.
BASE = {
    "accent": "#ff5a1f", "accentD": "#e2480f", "onAccentSoft": "#3a1a0c", "blue": "#2453d6",
    "night": "#0e0f11", "card": "#17181b", "card2": "#16171a", "card3": "#1b1c20", "card4": "#26272b", "card5": "#101216", "card6": "#0b0b0d",
    "line": "#2a2b2f", "bg": "#f5f2ec", "inkSoft": "#55524c", "lineL": "#dcd6cb", "light": "#efece6", "soft": "#a9a59d", "soft2": "#d6d2ca", "soft3": "#c9c5bd",
}

VARIANTES = {
    "lp1": dict(nome="Brasa", desc="O laranja do Chuá em vários tons: do âmbar ao vermelho-tijolo, sobre um escuro quente.",
        accent="#ff6a1f", accentD="#d9480f", accent2="#ffb03a", accent3="#c2330a", onAccentSoft="#4a1d08", blue="#ff8a3d",
        night="#130d0a", card="#1e1612", card2="#1c1411", card3="#231a15", card4="#2e231d", card5="#160f0c", card6="#0d0806",
        line="#3a2c24", bg="#f8efe5", inkSoft="#5e4c40", lineL="#e8d6c4", light="#fbefe2", soft="#c2ab98", soft2="#e6d3c1", soft3="#d8c3b0"),
    "lp2": dict(nome="Noite de jogo", desc="Azul-marinho de ginásio com amarelo-ouro de placar.",
        accent="#ffc21a", accentD="#e6a700", accent2="#ffe27a", accent3="#ff9f1a", onAccentSoft="#4a3600", blue="#3b82f6",
        night="#0a1222", card="#111c33", card2="#101a30", card3="#16223c", card4="#1f2d4b", card5="#0c1528", card6="#070d1a",
        line="#26365a", bg="#eef2f8", inkSoft="#46536b", lineL="#cfd8e6", light="#eef3fb", soft="#93a2bd", soft2="#c9d4e6", soft3="#b7c3d8"),
    "lp3": dict(nome="Quadra verde", desc="Verde-limão de quadra com grafite e toques de menta.",
        accent="#3ddc84", accentD="#22b86a", accent2="#b6f36a", accent3="#12a3a0", onAccentSoft="#0b3a22", blue="#12a3a0",
        night="#0b110e", card="#141c18", card2="#131a16", card3="#18221d", card4="#223029", card5="#0e1511", card6="#070b09",
        line="#28362f", bg="#f0f5f1", inkSoft="#4b5a52", lineL="#d2e0d7", light="#ecf5ef", soft="#9db3a6", soft2="#cfe0d5", soft3="#bcd1c4"),
    # Layout e cores originais, mas cada parte laranja com um tom próprio, todos mais claros que o original.
    "lp4": dict(nome="Laranjas claros", desc="Original com cada seção laranja num tom diferente e mais claro.", accent="#ffad73", css="""
:root{--orD:#ff8f4d}
header{--or:#ffab70;--orD:#ff9658}
.hero{--or:#ff9c5e;--orD:#ff8746}
.band.or:not(#baixar){--or:#ffc195}
#como{--or:#ff9452}
#mapa{--or:#ffa262}
#treinos{--or:#ffb070}
.desafio{--or:#ff9d66}
#gravar{--or:#ffb87f}
.st{--or:#ffa875}
#planos{--or:#ffc48c;--orD:#ffb070}
#duvidas{--or:#ff9a5a}
#baixar{--or:#ffa96d}
.fixa{--or:#ffa063;--orD:#ff8c4a}
"""),
}


def rgb(h):
    h = h.lstrip("#"); return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def gerar(nome, p, src):
    s = src
    if "css" in p:
        s = s.replace("</style></head>", "\n/* variação %s: %s */%s</style></head>" % (nome, p["nome"], p["css"]), 1)
        return re.sub(r"<title>[^<]*</title>", "<title>Chuá basquete · %s</title>" % p["nome"], s, count=1)
    for k, v in BASE.items():
        if k in p: s = re.sub(re.escape(v) + r"\b", p[k], s, flags=re.I)
    a = rgb(p["accent"]); n = rgb(p["night"])
    s = s.replace("rgb(255 90 31/", "rgb(%d %d %d/" % a).replace("rgb(14 15 17/", "rgb(%d %d %d/" % n)
    # Mais tons: degradês nas faixas de destaque, nos botões, no plano em destaque e um brilho nas seções escuras.
    extra = """
/* variação %(id)s: %(nome)s */
.or{background:linear-gradient(120deg,%(accent3)s 0%%,%(accent)s 45%%,%(accent2)s 100%%)}
.b:not(.o){background:linear-gradient(135deg,%(accent2)s,%(accent)s 55%%,%(accentD)s);border-color:transparent}
.b:not(.o):hover{filter:brightness(1.06)}
.baixar .b,.plano.top .b{background:#141414}
.plano.top{background:linear-gradient(160deg,%(accent2)s,%(accent)s 50%%,%(accent3)s)}
.noite{background:radial-gradient(120%% 80%% at 85%% 0%%,%(card4)s 0%%,%(night)s 60%%)}
.tipo button[aria-pressed=true]{background:linear-gradient(135deg,%(accent2)s,%(accent)s)}
h1 em,h2 em{color:%(accent)s}
""" % dict(p, id=nome)
    s = s.replace("</style></head>", extra + "</style></head>", 1)
    s = re.sub(r"<title>[^<]*</title>", "<title>Chuá basquete · %s</title>" % p["nome"], s, count=1)
    return s


def seletor():
    """Botões para trocar de variação, só na prévia (artifact e computador local), nunca no site no ar."""
    itens = [("index.html", "Original", "#ff5a1f")] + [(k + ".html", "%s · %s" % (k.upper(), v["nome"]), v["accent"]) for k, v in VARIANTES.items()]
    bot = "".join('<a href="%s" style="display:flex;align-items:center;gap:8px;padding:8px 12px;border-radius:999px;background:#111;color:#fff;text-decoration:none;font:600 13px Barlow,sans-serif"><i style="width:14px;height:14px;border-radius:50%%;background:%s"></i>%s</a>' % (f, c, t) for f, t, c in itens)
    return ('<div id="cores" hidden style="position:fixed;z-index:99;right:12px;bottom:96px;display:flex;flex-direction:column;gap:6px;padding:8px;border-radius:16px;background:rgb(0 0 0/.55);backdrop-filter:blur(8px)">%s</div>'
            '<script>if(/claude|localhost|127\\.0\\.0\\.1/.test(location.hostname)||location.search.includes("cores"))document.getElementById("cores").hidden=false</script>') % bot


if __name__ == "__main__":
    src = open(os.path.join(SITE, "index.html"), encoding="utf-8").read()
    src = re.sub(r'<div id="cores".*?</script>', "", src, flags=re.S)
    sel = seletor()
    open(os.path.join(SITE, "index.html"), "w", encoding="utf-8").write(src.replace("</main>", "</main>\n" + sel, 1))
    for k, p in VARIANTES.items():
        open(os.path.join(SITE, k + ".html"), "w", encoding="utf-8").write(gerar(k, p, src).replace("</main>", "</main>\n" + sel, 1))
        print(k, p["nome"])
