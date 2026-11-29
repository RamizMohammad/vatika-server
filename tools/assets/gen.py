"""EventFlow brand and illustration assets. One definition -> Android vectors, SVG files, PNG icons, gallery page."""
import os, io, html

GOLD, INK, INDIGO, WINE, IVORY, SAFFRON = "#B8925A", "#1C1B1F", "#2B2A5E", "#7A1631", "#FAF7F2", "#C8641E"
EFGOLD = "#C8A46A"
SKIN1, SKIN2, SKIN3 = "#C68B59", "#A86B3C", "#D9A066"
ANDROID_TOKENS = {"gold": "@color/ef_accent"}
SVG_TOKENS = {"gold": GOLD}

def circle(cx, cy, r):
    return f"M{cx-r},{cy}a{r},{r} 0 1,0 {2*r},0a{r},{r} 0 1,0 {-2*r},0Z"

def ellipse(cx, cy, rx, ry):
    return f"M{cx-rx},{cy}a{rx},{ry} 0 1,0 {2*rx},0a{rx},{ry} 0 1,0 {-2*rx},0Z"

def line(d, color="gold", w=1.4):
    return {"d": d, "stroke": color, "sw": w}

def fill(d, color, alpha=None):
    return {"d": d, "fill": color, "alpha": alpha}

# ---------------------------------------------------------------- brand mark (64 x 64)
# A mandap arch with a flowing 'E' inside: an event, and the flow of the day.
MARK = [
    line("M14,56V31C14,19 23,11 32,7C41,11 50,19 50,31V56", "mark", 4),
    line(circle(32, 3.6, 2.2), "mark", 2.2),
    line("M24,30V50M24,30H40M24,40C28.5,36.5 31.5,43.5 37,40M24,50H40", "mark", 4),
    line("M8,58.5H56", "mark", 3),
]

LINE_ART = {
  # name: (w, h, shapes, used for)
  "ill_calendar": (132, 112, [
      line("M36,22h60a6,6 0 0 1 6,6v52a6,6 0 0 1 -6,6h-60a6,6 0 0 1 -6,-6v-52a6,6 0 0 1 6,-6z"),
      line("M30,38h72M48,16v12M84,16v12"),
      line("M42,50h6M58,50h6M74,50h6M88,50h6M42,62h6M58,62h6M42,74h6M58,74h6"),
      line(circle(83, 70, 6.5)), line(circle(83, 70, 2.2)),
      line("M14,98h104M112,24v8M108,28h8"),
  ], "No bookings"),
  "ill_enquiries": (132, 112, [
      line("M24,28h52a8,8 0 0 1 8,8v20a8,8 0 0 1 -8,8h-36l-10,10v-10h-6a8,8 0 0 1 -8,-8v-20a8,8 0 0 1 8,-8z"),
      line("M34,42h34M34,52h22"),
      line("M90,70h16a6,6 0 0 1 6,6v12a6,6 0 0 1 -6,6h-2v8l-8,-8h-6a6,6 0 0 1 -6,-6v-12a6,6 0 0 1 6,-6z"),
      line(circle(92, 82, 1.2)), line(circle(98, 82, 1.2)), line(circle(104, 82, 1.2)),
      line("M14,106h70"),
  ], "No enquiries"),
  "ill_people": (132, 112, [
      line(circle(52, 38, 11)),
      line("M30,86c0,-14 10,-24 22,-24s22,10 22,24"),
      line(circle(84, 46, 9)),
      line("M75.5,72c2.4,-3 5.3,-5 8.5,-5c9,0 16,8 16,19"),
      line("M18,92h96M108,26v8M104,30h8"),
  ], "No people / staff"),
  "ill_tent": (132, 112, [
      line("M22,84L66,34l44,50"),
      line("M66,34v-12M66,22l10,4 -10,4"),
      line("M34,70c4,4 8.7,4 12.7,0c4,4 8.7,4 12.7,0c4,4 8.7,4 12.7,0c4,4 8.7,4 12.7,0c4,4 8.7,4 12.7,0"),
      line("M60,84V79a6,6 0 0 1 12,0v5"),
      line("M12,84h108M20,92h92"),
  ], "No vendors"),
  "ill_ledger": (132, 112, [
      line("M66,34c-10,-6 -26,-8 -40,-6v52c14,-2 30,0 40,6c10,-6 26,-8 40,-6v-52c-14,-2 -30,0 -40,6z"),
      line("M66,34v52"),
      line("M34,42h22M34,50h22M34,58h16"),
      line("M80,42h16M80,48h16M86,42c8,0 8,12 0,12h-6l12,12"),
      line(ellipse(104, 96, 10, 3)), line("M94,96v5a10,3 0 0 0 20,0v-5"),
      line("M14,102h76"),
  ], "No entries in Hisaab"),
  "ill_tasks": (132, 112, [
      line("M38,22h56a6,6 0 0 1 6,6v64a6,6 0 0 1 -6,6h-56a6,6 0 0 1 -6,-6v-64a6,6 0 0 1 6,-6z"),
      line("M54,17h24v10h-24z"),
      line("M44,46l4,4 8,-8M62,46h26M44,62l4,4 8,-8M62,62h26M44,74h8v8h-8zM62,78h18"),
      line("M14,104h104"),
  ], "No tasks / coming next"),
  "ill_photos": (132, 112, [
      line("M26,26h80a6,6 0 0 1 6,6v50a6,6 0 0 1 -6,6h-80a6,6 0 0 1 -6,-6v-50a6,6 0 0 1 6,-6z"),
      line("M26,80l20,-22 14,14 10,-8 22,16"),
      line(circle(88, 42, 5)),
      line("M14,100h104M18,16v8M14,20h8"),
  ], "No photos yet"),
  "ill_bell": (132, 112, [
      line("M66,26c-14,0 -22,10 -22,24v14l-6,10h56l-6,-10v-14c0,-14 -8,-24 -22,-24z"),
      line("M60,80a6,6 0 0 0 12,0M66,20v6"),
      line("M32,40l-6,-4M100,40l6,-4M28,56h-8M104,56h8"),
      line("M30,96h72"),
  ], "No updates"),
  "ill_lock": (132, 112, [
      line("M44,52h44a6,6 0 0 1 6,6v30a6,6 0 0 1 -6,6h-44a6,6 0 0 1 -6,-6v-30a6,6 0 0 1 6,-6z"),
      line("M50,52v-10a16,16 0 0 1 32,0v10"),
      line(circle(66, 69, 4)), line("M66,73v8"),
      line("M24,102h84"),
  ], "Not allowed"),
  "ill_hourglass": (132, 112, [
      line("M46,18h40M46,100h40"),
      line("M50,18c0,18 28,24 28,41s-28,23 -28,41M82,18c0,18 -28,24 -28,41s28,23 28,41"),
      line("M58,94c4,-6 12,-6 16,0z"),
      line("M66,58v8"),
  ], "Code ended / time over"),
  "ill_diya": (132, 112, [
      line("M38,78c4,12 52,12 56,0z"),
      line("M32,78h68M52,92h28"),
      line("M66,70c-7,-8 0,-16 0,-26c0,10 7,18 0,26z"),
      line("M30,34v12M24,40h12M100,28v12M94,34h12M108,58v8M104,62h8M22,60v6M19,63h6"),
  ], "Success / celebration"),
  "ill_rooms": (132, 112, [
      line("M20,86V50M20,70h92v16M112,70V62a8,8 0 0 0 -8,-8h-44v16"),
      line("M28,60h20a5,5 0 0 1 0,10h-20z"),
      line("M14,86h104"),
      line("M96,20a10,10 0 1 0 10,14a8,8 0 1 1 -10,-14z"),
  ], "No guest rooms"),
  "ill_reports": (132, 112, [
      line("M30,64h10v26h-10zM50,48h10v42h-10zM70,56h10v34h-10zM90,38h10v52h-10z"),
      line("M28,50l22,-16 20,8 24,-20M88,20l6,2 -2,6"),
      line("M20,90h92"),
  ], "Nothing in these dates"),
}

def marigolds(points, r=3.2):
    out = []
    for (x, y) in points:
        out.append(fill(circle(x, y, r), "#F0A020"))
        out.append(fill(circle(x, y, r * 0.38), "#C8641E"))
    return out

EYES = lambda y, lx, rx: [fill(circle(lx, y, 1.8), INK), fill(circle(rx, y, 1.8), INK)]
SHADOW = fill(ellipse(60, 133, 32, 4.5), "#ECE6DC")

CHARACTERS = {
  "char_owner": (120, 140, [
      SHADOW,
      fill("M28,132v-32c0,-15 13,-25 32,-25s32,10 32,25v32z", WINE),
      fill("M28,132v-32c0,-12 8,-21 21,-24l7,56z", GOLD),
      fill("M92,132v-32c0,-12 -8,-21 -21,-24l-7,56z", GOLD),
      fill("M81,93l7,1.5 -2.5,5.5z", IVORY),
      fill("M53,64h14v12h-14z", SKIN1),
      fill(circle(42, 51, 4), SKIN1), fill(circle(78, 51, 4), SKIN1),
      fill(circle(60, 49, 18), SKIN1),
      fill("M42,46c0,-14 8,-20 18,-20s18,6 18,20c-4,-6 -10,-9 -18,-9s-14,3 -18,9z", "#9A96A3"),
      *EYES(48, 53, 67),
      fill("M51,57c3,3 6,3 9,1c3,2 6,2 9,-1c-2,5 -16,5 -18,0z", "#4A4650"),
      line("M55,62.5c3,2 7,2 10,0", INK, 1.4),
  ], "Owner (Anil ji)"),
  "char_manager": (120, 140, [
      SHADOW,
      fill("M30,132v-30c0,-16 12,-26 30,-26s30,10 30,26v30z", INDIGO),
      fill("M40,80l42,52h-13l-35,-44z", EFGOLD),
      fill("M53,64h14v12h-14z", SKIN3),
      fill(circle(60, 49, 17), SKIN3),
      fill("M42,50c-2,-16 8,-24 18,-24s20,8 18,24c-3,-8 -9,-12 -18,-12s-15,4 -18,12z", INK),
      fill(circle(60, 27, 7), INK),
      fill(circle(60, 41.5, 1.5), WINE),
      *EYES(49, 53.5, 66.5),
      line("M55,57c3,2.4 7,2.4 10,0", INK, 1.4),
      fill("M72,98h20v26h-20z", IVORY),
      fill("M78,95h8v6h-8z", GOLD),
      line("M76,108h12M76,114h8", "#8E8A96", 1.4),
  ], "Manager"),
  "char_accountant": (120, 140, [
      SHADOW,
      fill("M30,132v-30c0,-16 12,-26 30,-26s30,10 30,26v30z", "#2F6FB0"),
      line("M50,77l10,10 10,-10", IVORY, 2),
      fill("M53,64h14v12h-14z", SKIN2),
      fill(circle(60, 49, 17), SKIN2),
      fill("M43,47c0,-14 8,-21 17,-21s17,7 17,21c-2,-5 -6,-8 -17,-9c-8,0 -14,3 -17,9z", INK),
      line(circle(53, 49, 5), INK, 1.6), line(circle(67, 49, 5), INK, 1.6), line("M58,49h4", INK, 1.6),
      fill(circle(53, 49, 1.5), INK), fill(circle(67, 49, 1.5), INK),
      line("M55,58c3,2.4 7,2.4 10,0", INK, 1.4),
      fill("M38,102h44v20h-44z", WINE),
      line("M60,102v20", GOLD, 1.4), line("M44,108h10M66,108h10", EFGOLD, 1.4),
  ], "Accountant"),
  "char_worker": (120, 140, [
      SHADOW,
      fill("M30,132v-30c0,-16 12,-26 30,-26s30,10 30,26v30z", SAFFRON),
      fill("M68,90h12v9h-12z", IVORY),
      fill("M53,64h14v12h-14z", SKIN2),
      fill(circle(60, 50, 17), SKIN2),
      fill("M42,42c2,-11 10,-16 18,-16s16,5 18,16z", INDIGO),
      line("M60,42h25", INDIGO, 4),
      *EYES(50, 53.5, 66.5),
      line("M55,58.5c3,2.4 7,2.4 10,0", INK, 1.4),
      *marigolds([(36, 90), (39, 97), (43, 104), (48, 110), (54, 115), (60, 118), (66, 115), (72, 110), (77, 104)]),
  ], "Worker / decorator"),
  "char_family": (120, 140, [
      fill(ellipse(60, 133, 44, 4.5), "#ECE6DC"),
      # groom
      fill("M16,132v-28c0,-12 9,-20 22,-20s22,8 22,20v28z", "#F3E9D8"),
      fill(circle(38, 100, 1.6), GOLD), fill(circle(38, 108, 1.6), GOLD), fill(circle(38, 116, 1.6), GOLD),
      fill("M33,78h10v8h-10z", SKIN1),
      fill(circle(38, 66, 13), SKIN1),
      fill("M24,62c0,-11 7,-18 14,-18s14,7 14,18c-4,-4 -8,-5.5 -14,-5.5s-10,1.5 -14,5.5z", SAFFRON),
      line("M45,46c2,-6 6,-8 9,-6", GOLD, 1.6),
      fill(circle(33.5, 66, 1.6), INK), fill(circle(42.5, 66, 1.6), INK),
      line("M34.5,72c2,1.6 5,1.6 7,0", INK, 1.3),
      # bride
      fill("M62,132l6,-30c2,-10 8,-16 14,-16s12,6 14,16l6,30z", WINE),
      fill("M68,66c0,-13 6,-21 14,-21s14,8 14,21l5,22h-38z", GOLD, 0.85),
      fill("M77,79h10v8h-10z", SKIN3),
      fill(circle(82, 66, 12), SKIN3),
      fill("M70,64c0,-8 5,-13 12,-13s12,5 12,13c-3,-4 -7,-6 -12,-6s-9,2 -12,6z", INK),
      fill(circle(82, 59, 1.3), WINE),
      fill(circle(78, 66, 1.6), INK), fill(circle(86, 66, 1.6), INK),
      line("M78.5,71.5c2,1.6 5,1.6 7,0", INK, 1.3),
      # heart
      fill("M60,30c-3,-4 -9,-2 -8,3c1,4 8,8 8,8s7,-4 8,-8c1,-5 -5,-7 -8,-3z", WINE),
  ], "Family (client app)"),
}

# Drawings the app now takes from a supplied picture (drawable-nodpi), not from here.
APP_OVERRIDES = {"char_family", "char_owner", "char_worker"}

# ---------------------------------------------------------------- writers

def svg_attrs(s, tokens):
    a = [f'd="{s["d"]}"']
    if "stroke" in s:
        a += [f'fill="none"', f'stroke="{tokens.get(s["stroke"], s["stroke"])}"', f'stroke-width="{s["sw"]}"', 'stroke-linecap="round"', 'stroke-linejoin="round"']
    else:
        a.append(f'fill="{tokens.get(s["fill"], s["fill"])}"')
        if s.get("alpha") is not None:
            a.append(f'fill-opacity="{s["alpha"]}"')
    return " ".join(a)

def to_svg(w, h, shapes, tokens=SVG_TOKENS, extra=""):
    body = "".join(f"<path {svg_attrs(s, tokens)}/>" for s in shapes)
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" width="{w}" height="{h}">{extra}{body}</svg>'

def android_path(s, tokens):
    if "stroke" in s:
        return (f'    <path android:strokeColor="{tokens.get(s["stroke"], s["stroke"])}" android:strokeWidth="{s["sw"]}" '
                f'android:strokeLineCap="round" android:strokeLineJoin="round"\n        android:pathData="{s["d"]}" />')
    alpha = f' android:fillAlpha="{s["alpha"]}"' if s.get("alpha") is not None else ""
    return f'    <path android:fillColor="{tokens.get(s["fill"], s["fill"])}"{alpha}\n        android:pathData="{s["d"]}" />'

def to_vector(w, h, shapes, comment, tokens=ANDROID_TOKENS):
    paths = "\n".join(android_path(s, tokens) for s in shapes)
    return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- {comment}. Generated by tools/assets/gen.py; change the drawing there, not here. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="{w}dp"
    android:height="{h}dp"
    android:viewportWidth="{w}"
    android:viewportHeight="{h}">
{paths}
</vector>
'''

def main(app_res, console_img, out_dir):
    os.makedirs(out_dir, exist_ok=True)
    os.makedirs(console_img, exist_ok=True)
    gallery = []
    # Line art and characters -> Android vectors + SVG files
    for group, items in (("Empty states", LINE_ART), ("Characters", CHARACTERS)):
        for name, (w, h, shapes, use) in items.items():
            if name not in APP_OVERRIDES:
                with open(os.path.join(app_res, "drawable", f"{name}.xml"), "w") as f:
                    f.write(to_vector(w, h, shapes, use))
            svg = to_svg(w, h, shapes)
            with open(os.path.join(console_img, f"{name}.svg"), "w") as f:
                f.write(svg)
            gallery.append((group, name, use, svg))

    # Brand mark
    mark_gold = {"mark": EFGOLD}
    mark_svg = to_svg(64, 64, MARK, mark_gold)
    tile = '<rect width="64" height="64" rx="14" fill="#2B2A5E"/>'
    files = {
        "eventflow-mark.svg": to_svg(64, 64, MARK, {"mark": INDIGO}),
        "eventflow-mark-gold.svg": mark_svg,
        "favicon.svg": '<svg xmlns="http://www.w3.org/2000/svg" viewBox="-6 -6 76 76"><rect x="-6" y="-6" width="76" height="76" rx="16" fill="#2B2A5E"/>'
                       + "".join("<path " + svg_attrs(s, mark_gold) + "/>" for s in MARK) + "</svg>",
    }
    indigo_mark = "".join("<path " + svg_attrs(s, {"mark": INDIGO}) + "/>" for s in MARK)
    lockup = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 300 64" width="300" height="64">'
              f'{indigo_mark}'
              f'<text x="74" y="44" font-family="Playfair Display, Georgia, serif" font-weight="600" font-size="34" fill="{INDIGO}">EventFlow</text>'
              f'<path d="M76,54h52" stroke="{EFGOLD}" stroke-width="2" stroke-linecap="round"/></svg>')
    files["eventflow-logo.svg"] = lockup
    for n, s in files.items():
        with open(os.path.join(console_img, n), "w") as f:
            f.write(s)
    gallery.insert(0, ("Brand", "eventflow-logo", "Logo lockup (console header)", lockup))
    gallery.insert(1, ("Brand", "favicon", "App icon / favicon", files["favicon.svg"]))
    gallery.insert(2, ("Brand", "eventflow-mark", "Mark on light", files["eventflow-mark.svg"]))

    # Android adaptive launcher icon: indigo field, gold mark inside the 66dp safe zone.
    with open(os.path.join(app_res, "drawable", "ic_launcher_background.xml"), "w") as f:
        f.write('''<?xml version="1.0" encoding="utf-8"?>
<!-- EventFlow indigo. Generated by tools/assets/gen.py. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#2B2A5E" android:pathData="M0,0h108v108h-108z" />
</vector>
''')
    scale = 0.78  # mark 64 -> 50dp, well inside the 66dp safe zone
    off = (108 - 64 * scale) / 2
    fg_paths = "\n".join("    " + android_path(s, mark_gold) for s in MARK)
    with open(os.path.join(app_res, "drawable", "ic_launcher_foreground.xml"), "w") as f:
        f.write(f'''<?xml version="1.0" encoding="utf-8"?>
<!-- EventFlow mark (mandap arch with a flowing E). Generated by tools/assets/gen.py. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <group android:translateX="{off:.2f}" android:translateY="{off + 1:.2f}" android:scaleX="{scale}" android:scaleY="{scale}">
{fg_paths}
    </group>
</vector>
''')
    with open(os.path.join(app_res, "drawable", "ic_eventflow_mark.xml"), "w") as f:
        f.write(to_vector(64, 64, MARK, "EventFlow mark (splash and entry screens)", {"mark": "@color/ef_indigo"}))

    # Legacy launcher icons (Android 7 - 7.1) as webp, rendered from the same drawing.
    import cairosvg
    from PIL import Image, ImageDraw
    full = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108"><rect width="108" height="108" fill="#2B2A5E"/>'
            f'<g transform="translate({off:.2f},{off + 1:.2f}) scale({scale})">' + "".join("<path " + svg_attrs(s, mark_gold) + "/>" for s in MARK) + '</g></svg>')
    for folder, px in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)):
        png = cairosvg.svg2png(bytestring=full.encode(), output_width=px * 2, output_height=px * 2)
        img = Image.open(io.BytesIO(png)).convert("RGBA").resize((px, px), Image.LANCZOS)
        # crop the 108 canvas to its middle 72 (as launchers do), then mask
        inset = int(px * 18 / 108)
        big = Image.open(io.BytesIO(cairosvg.svg2png(bytestring=full.encode(), output_width=px * 3, output_height=px * 3))).convert("RGBA")
        b = big.size[0]; c = int(b * 18 / 108)
        crop = big.crop((c, c, b - c, b - c)).resize((px, px), Image.LANCZOS)
        for name, radius in (("ic_launcher", int(px * 0.22)), ("ic_launcher_round", px // 2)):
            mask = Image.new("L", (px, px), 0)
            ImageDraw.Draw(mask).rounded_rectangle((0, 0, px - 1, px - 1), radius=radius, fill=255)
            out = Image.new("RGBA", (px, px), (0, 0, 0, 0))
            out.paste(crop, (0, 0), mask)
            out.save(os.path.join(app_res, f"mipmap-{folder}", f"{name}.webp"), "WEBP", quality=95)
    # Play Store icon 512
    big = Image.open(io.BytesIO(cairosvg.svg2png(bytestring=full.encode(), output_width=768, output_height=768))).convert("RGB")
    big.crop((128, 128, 640, 640)).save(os.path.join(out_dir, "play-store-icon-512.png"))

    # Gallery page
    groups = {}
    for g, n, use, svg in gallery:
        groups.setdefault(g, []).append((n, use, svg))
    with open(os.path.join(out_dir, "gallery_items.html"), "w") as f:
        for g, items in groups.items():
            f.write(f'<section class="band"><h2>{html.escape(g)}</h2><div class="grid">')
            for n, use, svg in items:
                f.write(f'<figure class="tile{" char" if n.startswith("char") else ""}{" brand" if g == "Brand" else ""}"><div class="art">{svg}</div>'
                        f'<figcaption><b>{html.escape(use)}</b><code>{html.escape(n)}</code></figcaption></figure>')
            f.write('</div></section>')
    print("ok", len(gallery), "assets")

if __name__ == "__main__":
    import sys
    main(*sys.argv[1:4])
