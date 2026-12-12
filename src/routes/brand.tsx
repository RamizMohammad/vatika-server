import { createFileRoute } from "@tanstack/react-router";
import { Download } from "lucide-react";
import { useT } from "@/lib/i18n";
import { pageHead } from "@/lib/seo";
import { Section } from "@/components/site/PageHero";
import { SITE } from "@/lib/site";

export const Route = createFileRoute("/brand")({
  head: () => pageHead("/brand", "Brand and press kit", "EventFlow logos, app icon, illustrations, colours and store graphics."),
  component: Page,
});

type Asset = { file: string; en: string; hi: string; bg?: string };

const logos: Asset[] = [
  { file: "/brand/play/eventflow-play-icon-512.png", en: "Play Store icon, 512 px", hi: "Play Store आइकन, 512 px", bg: "bg-[#2B2A5E]" },
  { file: "/brand/eventflow-app-icon-512.png", en: "App icon, flat, 512 px", hi: "ऐप आइकन, 512 px", bg: "bg-[#2B2A5E]" },
  { file: "/brand/eventflow-app-icon.svg", en: "App icon, SVG", hi: "ऐप आइकन, SVG", bg: "bg-[#2B2A5E]" },
  { file: "/brand/eventflow-mark.svg", en: "Mark, indigo (light backgrounds)", hi: "चिह्न, इंडिगो", bg: "bg-[#FAF7F2]" },
  { file: "/brand/eventflow-mark-gold.svg", en: "Mark, gold (dark backgrounds)", hi: "चिह्न, सुनहरा", bg: "bg-[#2B2A5E]" },
  { file: "/brand/eventflow-emblem-gold.png", en: "Mandap emblem, gold", hi: "मंडप प्रतीक, सुनहरा", bg: "bg-[#FAF7F2]" },
  { file: "/brand/eventflow-emblem-white.png", en: "Mandap emblem, high resolution", hi: "मंडप प्रतीक, हाई-रेज़", bg: "bg-[#2B2A5E]" },
];
const art: Asset[] = [
  { file: "/brand/illustration-owner.webp", en: "Venue owner", hi: "वेन्यू मालिक", bg: "bg-[#FAF7F2]" },
  { file: "/brand/illustration-worker.webp", en: "Venue worker", hi: "कर्मचारी", bg: "bg-[#FAF7F2]" },
  { file: "/brand/illustration-family.webp", en: "The family", hi: "परिवार", bg: "bg-[#FAF7F2]" },
];
const store: Asset[] = [
  { file: "/brand/play/feature-graphic.png", en: "Feature graphic, 1024 × 500", hi: "फ़ीचर ग्राफ़िक", bg: "bg-[#2B2A5E]" },
  ...Array.from({ length: 8 }, (_, i) => ({ file: `/brand/play/screen-${i + 1}.png`, en: `Store screenshot ${i + 1}, 1080 × 1920`, hi: `स्टोर स्क्रीनशॉट ${i + 1}` })),
];
const colours = [
  ["Indigo", "#2B2A5E", "EventFlow brand"],
  ["Gold", "#C8A46A", "Accents, rings, emblem"],
  ["Ivory", "#FAF7F2", "App ground"],
  ["Ink", "#1C1B1F", "Text"],
  ["Maroon", "#7A1631", "Default venue colour"],
  ["Saffron", "#C8641E", "Worker app buttons"],
] as const;

function Tile({ a, tall }: { a: Asset; tall?: boolean }) {
  const t = useT();
  return (
    <a href={a.file} download className="group block overflow-hidden rounded-2xl border border-border bg-muted/40 transition hover:border-primary">
      <div className={`grid place-items-center p-6 ${tall ? "aspect-[9/16]" : "aspect-[4/3]"} ${a.bg ?? "bg-muted"}`}>
        <img src={a.file} alt="" loading="lazy" className="max-h-full max-w-full object-contain transition duration-500 group-hover:scale-105" />
      </div>
      <div className="flex items-center justify-between gap-3 px-4 py-3 text-sm">
        <span>{t(a.en, a.hi)}</span>
        <Download className="size-4 text-accent" />
      </div>
    </a>
  );
}

function Page() {
  const t = useT();
  return (
    <div className="pt-24">
      <Section eyebrow={t("Press kit", "प्रेस किट")} title={t("EventFlow brand", "EventFlow ब्रांड")} sub={t("Logos, icon, illustrations and store graphics. Please don't stretch, recolour or redraw the mark.", "लोगो, आइकन, चित्र और स्टोर ग्राफ़िक्स। चिह्न को खींचें, रंग न बदलें, दोबारा न बनाएँ।")}>
        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">{logos.map((a) => <Tile key={a.file} a={a} />)}</div>
      </Section>
      <Section title={t("Colours", "रंग")}>
        <div className="grid gap-4 sm:grid-cols-3 lg:grid-cols-6">
          {colours.map(([n, hex, use]) => (
            <div key={hex} className="overflow-hidden rounded-2xl border border-border">
              <div className="h-24" style={{ background: hex }} />
              <div className="p-3 text-sm">
                <p className="font-semibold">{n}</p>
                <p className="font-mono text-muted-foreground">{hex}</p>
                <p className="text-muted-foreground">{use}</p>
              </div>
            </div>
          ))}
        </div>
      </Section>
      <Section title={t("Illustrations", "चित्र")}>
        <div className="grid gap-5 sm:grid-cols-3">{art.map((a) => <Tile key={a.file} a={a} />)}</div>
      </Section>
      <Section title={t("Google Play graphics", "Google Play ग्राफ़िक्स")}>
        <div className="mb-5"><Tile a={store[0]!} /></div>
        <div className="grid grid-cols-2 gap-5 sm:grid-cols-4">{store.slice(1).map((a) => <Tile key={a.file} a={a} tall />)}</div>
        <p className="mt-6 text-muted-foreground">{SITE.name} · {SITE.company} · {SITE.supportEmail}</p>
      </Section>
    </div>
  );
}
