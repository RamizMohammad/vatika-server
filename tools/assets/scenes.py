"""Illustrated venue scenes for the places that wait for real photos (app heroes, console sign-in).
Rendered to WebP for the app and SVG for the console. Edit here, then run: python3 scenes.py <app_res> <console_img>"""
import io, math, os, random, sys

def rng(seed):
    r = random.Random(seed)
    return r

def grad(id_, stops, x1=0, y1=0, x2=0, y2=1):
    s = "".join(f'<stop offset="{o}" stop-color="{c}" stop-opacity="{a}"/>' for o, c, a in stops)
    return f'<linearGradient id="{id_}" x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}">{s}</linearGradient>'

def rgrad(id_, stops, cx=0.5, cy=0.5, r=0.5):
    s = "".join(f'<stop offset="{o}" stop-color="{c}" stop-opacity="{a}"/>' for o, c, a in stops)
    return f'<radialGradient id="{id_}" cx="{cx}" cy="{cy}" r="{r}">{s}</radialGradient>'

GLOW = rgrad("glow", [(0, "#FFE3A3", 0.95), (0.35, "#FFC86A", 0.45), (1, "#FFB347", 0)])

def bulbs_on_curve(x1, y1, x2, y2, sag, n, r=4.5):
    """String lights hanging between two posts."""
    out = [f'<path d="M{x1},{y1} Q{(x1 + x2) / 2},{max(y1, y2) + sag * 2} {x2},{y2}" stroke="#2A2340" stroke-width="2" fill="none" opacity="0.8"/>']
    for i in range(1, n):
        t = i / n
        mx, my = (x1 + x2) / 2, max(y1, y2) + sag * 2
        x = (1 - t) ** 2 * x1 + 2 * (1 - t) * t * mx + t * t * x2
        y = (1 - t) ** 2 * y1 + 2 * (1 - t) * t * my + t * t * y2
        out.append(f'<circle cx="{x:.1f}" cy="{y + 6:.1f}" r="{r * 4}" fill="url(#glow)"/>')
        out.append(f'<circle cx="{x:.1f}" cy="{y + 6:.1f}" r="{r}" fill="#FFE7B0"/>')
    return "".join(out)

def treeline(y, w, color, seed, amp=60, step=46):
    r = rng(seed)
    d = f"M0,{y}"
    x = 0
    while x < w + step:
        h = r.uniform(amp * 0.4, amp)
        d += f" q{step / 2},{-h * 2} {step},0"
        x += step
    d += f" L{w},{y + 400} L0,{y + 400}Z"
    return f'<path d="{d}" fill="{color}"/>'

def marigold_strand(x, y1, y2, r=7, seed=0):
    out = [f'<path d="M{x},{y1}V{y2}" stroke="#5C3A12" stroke-width="1.2"/>']
    yy = y1 + r
    k = 0
    while yy < y2:
        c = "#F0A020" if k % 3 else "#E2571E"
        out.append(f'<circle cx="{x}" cy="{yy:.1f}" r="{r}" fill="{c}"/><circle cx="{x - r * 0.3:.1f}" cy="{yy - r * 0.3:.1f}" r="{r * 0.35}" fill="#FFD27A" opacity="0.7"/>')
        yy += r * 1.7
        k += 1
    return "".join(out)

def mandap(cx, base, w, h, pillar="#C8A46A", canopy="#7A1631", glow=True):
    """Four-pillar mandap seen from the front: dome canopy, pillars, garlands, steps."""
    left, right = cx - w / 2, cx + w / 2
    top = base - h
    pw = w * 0.06
    dome_h = h * 0.32
    parts = []
    if glow:
        parts.append(f'<ellipse cx="{cx}" cy="{base - h * 0.45}" rx="{w * 0.9}" ry="{h * 0.8}" fill="url(#glow)" opacity="0.55"/>')
    # steps
    parts.append(f'<rect x="{left - w * 0.06}" y="{base}" width="{w * 1.12}" height="{h * 0.05}" fill="#E9DCC3"/>')
    parts.append(f'<rect x="{left - w * 0.12}" y="{base + h * 0.05}" width="{w * 1.24}" height="{h * 0.05}" fill="#CDBB9A"/>')
    # back cloth
    parts.append(f'<rect x="{left + pw}" y="{top + dome_h}" width="{w - 2 * pw}" height="{h - dome_h}" fill="{canopy}" opacity="0.55"/>')
    # drapes
    for i in range(6):
        x = left + pw + (w - 2 * pw) * i / 6
        parts.append(f'<path d="M{x},{top + dome_h} q{(w - 2 * pw) / 12},{h * 0.18} {(w - 2 * pw) / 6},0" fill="#F3E9D8" opacity="0.85"/>')
    # pillars
    for x in (left, right - pw, cx - w * 0.22, cx + w * 0.22 - pw):
        parts.append(f'<rect x="{x}" y="{top + dome_h}" width="{pw}" height="{h - dome_h}" fill="{pillar}"/>')
        parts.append(f'<rect x="{x - pw * 0.25}" y="{base - pw * 0.6}" width="{pw * 1.5}" height="{pw * 0.6}" fill="#A8844E"/>')
        parts.append(f'<rect x="{x + pw * 0.62}" y="{top + dome_h}" width="{pw * 0.22}" height="{h - dome_h}" fill="#FFF4D6" opacity="0.35"/>')
    # canopy beam and dome
    parts.append(f'<rect x="{left - w * 0.04}" y="{top + dome_h - h * 0.05}" width="{w * 1.08}" height="{h * 0.06}" fill="{pillar}"/>')
    parts.append(f'<path d="M{left},{top + dome_h - h * 0.05} C{left + w * 0.05},{top + dome_h * 0.2} {cx - w * 0.2},{top + dome_h * 0.1} {cx},{top} '
                 f'C{cx + w * 0.2},{top + dome_h * 0.1} {right - w * 0.05},{top + dome_h * 0.2} {right},{top + dome_h - h * 0.05}Z" fill="{canopy}"/>')
    parts.append(f'<path d="M{cx},{top} v{-h * 0.06}" stroke="{pillar}" stroke-width="{pw * 0.5}" stroke-linecap="round"/>')
    parts.append(f'<circle cx="{cx}" cy="{top - h * 0.07}" r="{pw * 0.45}" fill="{pillar}"/>')
    # gold scallops on the dome edge
    n = 9
    for i in range(n):
        x = left + w * i / n
        parts.append(f'<path d="M{x},{top + dome_h - h * 0.05} q{w / n / 2},{h * 0.05} {w / n},0" fill="none" stroke="{pillar}" stroke-width="2.5"/>')
    # marigold strands at the pillars
    r = max(3.5, w * 0.012)
    for x in (left + pw / 2, right - pw / 2, cx - w * 0.22 + pw / 2, cx + w * 0.22 - pw / 2):
        parts.append(marigold_strand(x, top + dome_h + h * 0.01, top + dome_h + h * 0.32, r))
    return "".join(parts)

def chair(x, y, s=1.0, color="#F3E9D8"):
    return (f'<rect x="{x}" y="{y}" width="{14 * s}" height="{20 * s}" rx="{3 * s}" fill="{color}"/>'
            f'<rect x="{x - 1 * s}" y="{y + 18 * s}" width="{16 * s}" height="{5 * s}" rx="{2 * s}" fill="{color}"/>'
            f'<path d="M{x + 1 * s},{y + 23 * s}v{10 * s}M{x + 13 * s},{y + 23 * s}v{10 * s}" stroke="{color}" stroke-width="{1.6 * s}"/>')

def round_table(cx, cy, s=1.0):
    return (f'<ellipse cx="{cx}" cy="{cy + 30 * s}" rx="{46 * s}" ry="{8 * s}" fill="#000" opacity="0.25"/>'
            f'<path d="M{cx - 40 * s},{cy} h{80 * s} l{6 * s},{30 * s} h{-92 * s}z" fill="#F7F0E3"/>'
            f'<ellipse cx="{cx}" cy="{cy}" rx="{40 * s}" ry="{8 * s}" fill="#FFFFFF"/>'
            f'<circle cx="{cx}" cy="{cy - 10 * s}" r="{26 * s}" fill="url(#glow)"/>'
            f'<rect x="{cx - 3 * s}" y="{cy - 14 * s}" width="{6 * s}" height="{12 * s}" rx="{2 * s}" fill="#FFE7B0"/>')

def stars(w, h, n, seed):
    r = rng(seed)
    return "".join(f'<circle cx="{r.uniform(0, w):.0f}" cy="{r.uniform(0, h):.0f}" r="{r.uniform(0.6, 1.8):.1f}" fill="#FFFFFF" opacity="{r.uniform(0.3, 0.9):.2f}"/>' for _ in range(n))

# ---------------------------------------------------------------- scenes

def scene_lawn(w=1440, h=800):
    """Wedding lawn at dusk: tables, string lights, a small mandap far right."""
    defs = GLOW + grad("sky", [(0, "#221F4E", 1), (0.55, "#6B2B4E", 1), (1, "#F09A52", 1)]) + grad("grass", [(0, "#4E5A2E", 1), (1, "#1D2412", 1)]) \
        + rgrad("sun", [(0, "#FFD38A", 0.9), (1, "#FFB050", 0)])
    body = [f'<rect width="{w}" height="{h}" fill="url(#sky)"/>', stars(w, h * 0.35, 70, 3),
            f'<circle cx="{w * 0.72}" cy="{h * 0.62}" r="{h * 0.55}" fill="url(#sun)"/>',
            treeline(h * 0.6, w, "#3A2240", 5, 50, 70), treeline(h * 0.64, w, "#2A1A30", 9, 36, 52),
            f'<rect y="{h * 0.66}" width="{w}" height="{h * 0.34}" fill="url(#grass)"/>',
            mandap(w * 0.8, h * 0.68, w * 0.16, h * 0.28)]
    for (x1, x2, sag) in ((0, w * 0.5, 40), (w * 0.5, w, 40), (w * 0.1, w * 0.9, 70)):
        body.append(bulbs_on_curve(x1, h * 0.18, x2, h * 0.18, sag, 14))
    for i, (cx, cy, s) in enumerate(((w * 0.18, h * 0.74, 0.9), (w * 0.42, h * 0.76, 1.0), (w * 0.6, h * 0.82, 1.2), (w * 0.3, h * 0.88, 1.4))):
        body.append(chair(cx - 60 * s, cy - 14 * s, s * 1.1)); body.append(chair(cx + 46 * s, cy - 14 * s, s * 1.1))
        body.append(round_table(cx, cy, s))
    return defs, body

def scene_mandap(w=1440, h=800):
    """Close view of a marigold mandap at night with a toran, diyas and the sacred fire."""
    defs = GLOW + grad("bg", [(0, "#2A0C18", 1), (1, "#6E3A12", 1)], 0, 0, 1, 1) + rgrad("fire", [(0, "#FFF2B0", 1), (0.5, "#FF9A2E", 0.8), (1, "#E2571E", 0)])
    body = [f'<rect width="{w}" height="{h}" fill="url(#bg)"/>']
    # hanging marigold curtains in the back
    for i in range(0, 40):
        x = 20 + i * w / 40
        if w * 0.3 < x < w * 0.7:
            continue
        body.append(marigold_strand(x, 0, h * (0.55 + 0.25 * math.sin(i)), 8))
    body.append(mandap(w * 0.5, h * 0.84, w * 0.42, h * 0.74, canopy="#7A1631"))
    # toran across the top: leaves and flowers
    for i in range(30):
        x = i * w / 29
        body.append(f'<path d="M{x},{h * 0.04} q8,26 0,46 q-8,-20 0,-46z" fill="#3E7A3A"/>' if i % 2 else f'<circle cx="{x}" cy="{h * 0.07}" r="11" fill="#F0A020"/>')
    body.append(f'<path d="M0,{h * 0.04} H{w}" stroke="#C8A46A" stroke-width="4"/>')
    # fire altar
    body.append(f'<circle cx="{w * 0.5}" cy="{h * 0.8}" r="{h * 0.16}" fill="url(#fire)"/>')
    body.append(f'<path d="M{w * 0.5 - 50},{h * 0.84} h100 l-14,34 h-72z" fill="#8A5A2B"/>')
    body.append(f'<path d="M{w * 0.5},{h * 0.84} c-26,-24 -6,-50 0,-80 c6,30 26,56 0,80z" fill="#FFB43A"/>')
    body.append(f'<path d="M{w * 0.5},{h * 0.84} c-12,-12 -2,-26 0,-42 c2,16 12,30 0,42z" fill="#FFF0B8"/>')
    # diyas in front
    for i in range(9):
        x = w * 0.08 + i * w * 0.105
        if abs(x - w * 0.5) < 90:
            continue
        y = h * 0.95
        body.append(f'<circle cx="{x}" cy="{y - 18}" r="40" fill="url(#glow)"/>')
        body.append(f'<path d="M{x - 18},{y} q18,16 36,0z" fill="#B5652A"/>')
        body.append(f'<path d="M{x},{y - 2} c-6,-8 0,-16 0,-24 c0,8 6,16 0,24z" fill="#FFD27A"/>')
    return defs, body

def scene_stage(w=1440, h=800):
    """Banquet hall: three chandeliers, the couple's stage with drapes, flowers and a warm floor."""
    defs = GLOW + grad("wall", [(0, "#1E1B45", 1), (1, "#4A1A33", 1)]) + grad("floor", [(0, "#5A2A2E", 1), (1, "#1E0F14", 1)]) \
        + rgrad("spot", [(0, "#FFE0A0", 0.55), (1, "#FFB050", 0)])
    body = [f'<rect width="{w}" height="{h}" fill="url(#wall)"/>', f'<rect y="{h * 0.72}" width="{w}" height="{h * 0.28}" fill="url(#floor)"/>']
    # stage arch with drapes
    sx, sw, top = w * 0.28, w * 0.44, h * 0.2
    body.append(f'<ellipse cx="{w / 2}" cy="{h * 0.55}" rx="{w * 0.3}" ry="{h * 0.38}" fill="url(#spot)"/>')
    body.append(f'<path d="M{sx},{h * 0.7} V{top + 80} Q{w / 2},{top - 40} {sx + sw},{top + 80} V{h * 0.7}Z" fill="#F3E9D8" opacity="0.18"/>')
    for i in range(12):
        x = sx + sw * i / 12
        body.append(f'<path d="M{x},{h * 0.7} V{top + 90} q{sw / 24},-14 {sw / 12},0 V{h * 0.7}z" fill="{"#7A1631" if i % 2 else "#8E2040"}" opacity="0.9"/>')
    body.append(f'<path d="M{sx - 20},{top + 70} Q{w / 2},{top - 60} {sx + sw + 20},{top + 70}" stroke="#C8A46A" stroke-width="8" fill="none"/>')
    # stage platform and couple sofa
    body.append(f'<rect x="{sx - 60}" y="{h * 0.7}" width="{sw + 120}" height="{h * 0.05}" fill="#C8A46A"/>')
    body.append(f'<rect x="{w / 2 - 120}" y="{h * 0.56}" width="240" height="{h * 0.1}" rx="26" fill="#F3E9D8"/>')
    body.append(f'<rect x="{w / 2 - 140}" y="{h * 0.62}" width="280" height="{h * 0.08}" rx="14" fill="#E9DCC3"/>')
    body.append(f'<path d="M{w / 2 - 120},{h * 0.6} q120,-60 240,0" fill="none" stroke="#C8A46A" stroke-width="5"/>')
    # flower stands
    for x in (sx - 30, sx + sw + 30):
        body.append(f'<rect x="{x - 6}" y="{h * 0.5}" width="12" height="{h * 0.2}" fill="#C8A46A"/>')
        for j in range(14):
            a = j / 14 * math.tau
            body.append(f'<circle cx="{x + math.cos(a) * 30:.1f}" cy="{h * 0.48 + math.sin(a) * 22:.1f}" r="12" fill="{"#F3E9D8" if j % 2 else "#E7A9B8"}"/>')
    # chandeliers
    for (cx, s) in ((w * 0.16, 0.8), (w * 0.5, 1.15), (w * 0.84, 0.8)):
        cy = h * 0.14 * s + 30
        body.append(f'<path d="M{cx},0 V{cy - 40 * s}" stroke="#C8A46A" stroke-width="3"/>')
        body.append(f'<circle cx="{cx}" cy="{cy}" r="{120 * s}" fill="url(#glow)" opacity="0.8"/>')
        for k, ry in enumerate((0, 28, 52)):
            rx = (90 - k * 22) * s
            body.append(f'<ellipse cx="{cx}" cy="{cy + ry * s - 20 * s}" rx="{rx}" ry="{10 * s}" fill="none" stroke="#E6C88E" stroke-width="3"/>')
            for m in range(10 - k * 2):
                a = m / (10 - k * 2) * math.tau
                px, py = cx + math.cos(a) * rx, cy + ry * s - 20 * s + math.sin(a) * 10 * s
                body.append(f'<path d="M{px:.1f},{py:.1f} v{16 * s}" stroke="#FFF4D6" stroke-width="1.5" opacity="0.8"/><circle cx="{px:.1f}" cy="{py + 18 * s:.1f}" r="{3 * s}" fill="#FFF4D6"/>')
        body.append(f'<path d="M{cx},{cy + 40 * s} l{-8 * s},{14 * s} h{16 * s}z" fill="#E6C88E"/>')
    # floor reflections of lights
    for x in (w * 0.16, w * 0.5, w * 0.84):
        body.append(f'<ellipse cx="{x}" cy="{h * 0.86}" rx="{w * 0.08}" ry="{h * 0.03}" fill="#FFD38A" opacity="0.18"/>')
    # round tables in the foreground
    for (cx, s) in ((w * 0.12, 1.5), (w * 0.88, 1.5)):
        body.append(round_table(cx, h * 0.86, s))
    return defs, body

def scene_console(w=1000, h=1200):
    """Console sign-in: night lawn, a lit mandap, string lights and stars; dark bottom for the line of text."""
    defs = GLOW + grad("sky", [(0, "#14123A", 1), (0.6, "#2B2A5E", 1), (1, "#4A2250", 1)]) + grad("grass", [(0, "#2C3A1E", 1), (1, "#0E140A", 1)]) \
        + grad("fade", [(0, "#14123A", 0), (1, "#14123A", 0.92)])
    body = [f'<rect width="{w}" height="{h}" fill="url(#sky)"/>', stars(w, h * 0.45, 130, 11),
            f'<circle cx="{w * 0.8}" cy="{h * 0.12}" r="44" fill="#F6EBD2"/><circle cx="{w * 0.8 + 18}" cy="{h * 0.12 - 10}" r="40" fill="#1A1844"/>',
            treeline(h * 0.56, w, "#1E1A3C", 21, 70, 80), treeline(h * 0.6, w, "#151230", 23, 50, 60),
            f'<rect y="{h * 0.62}" width="{w}" height="{h * 0.38}" fill="url(#grass)"/>',
            mandap(w * 0.5, h * 0.64, w * 0.46, h * 0.36)]
    body.append(bulbs_on_curve(-20, h * 0.26, w * 0.5, h * 0.3, 40, 10))
    body.append(bulbs_on_curve(w * 0.5, h * 0.3, w + 20, h * 0.26, 40, 10))
    for (cx, cy, s) in ((w * 0.16, h * 0.72, 1.0), (w * 0.84, h * 0.72, 1.0), (w * 0.3, h * 0.8, 1.3), (w * 0.72, h * 0.81, 1.3)):
        body.append(chair(cx - 60 * s, cy - 14 * s, s * 1.1)); body.append(chair(cx + 46 * s, cy - 14 * s, s * 1.1))
        body.append(round_table(cx, cy, s))
    body.append(f'<rect y="{h * 0.62}" width="{w}" height="{h * 0.38}" fill="url(#fade)"/>')
    return defs, body

SCENES = {"scene_lawn": scene_lawn, "scene_mandap": scene_mandap, "scene_stage": scene_stage, "scene_console": scene_console}

def svg(fn):
    import inspect
    sig = inspect.signature(fn)
    w, h = sig.parameters["w"].default, sig.parameters["h"].default
    defs, body = fn()
    return w, h, f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" width="{w}" height="{h}" preserveAspectRatio="xMidYMid slice"><defs>{defs}</defs>{"".join(body)}</svg>'

def main(app_res, console_img):
    import cairosvg
    from PIL import Image
    os.makedirs(os.path.join(app_res, "drawable-nodpi"), exist_ok=True)
    for name, fn in SCENES.items():
        w, h, s = svg(fn)
        with open(os.path.join(console_img, f"{name}.svg"), "w") as f:
            f.write(s)
        png = cairosvg.svg2png(bytestring=s.encode(), output_width=w, output_height=h)
        img = Image.open(io.BytesIO(png)).convert("RGB")
        img.save(os.path.join(console_img, f"{name}.webp"), "WEBP", quality=82)
        if name != "scene_console":
            img.save(os.path.join(app_res, "drawable-nodpi", f"{name}.webp"), "WEBP", quality=80)
    print("scenes ok")

if __name__ == "__main__":
    main(*sys.argv[1:3])
