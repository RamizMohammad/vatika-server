import { useCallback, useEffect, useLayoutEffect, useRef, useState, type ReactNode, type RefObject } from "react";
import { ArrowLeft, ArrowRight, ArrowUp, Check, CircleAlert, Loader, X } from "lucide-react";
import { useT } from "@/lib/i18n";
import { formatINR } from "@/lib/site";
import { AppButton, DemoButton } from "@/components/site/Cta";
import aerial from "@/assets/venue-aerial.jpg.asset.json";
import veranda from "@/assets/veranda.jpg.asset.json";
import team from "@/assets/team-prep.jpg.asset.json";

/*
 * Full-screen "fly through the venue" hero:
 *   aerial view (pick a space) -> dive into the space -> step inside on event day.
 *
 * All positions below are in % of the PHOTO, not the screen, so they stay on the
 * right spot however the photo is cropped. To find a point: run `npm run dev`,
 * hold Alt (Option on Mac) and click the photo — the % values are logged to the console.
 */

type Pt = { x: number; y: number };
type L = { en: string; hi: string };
type SceneId = "aerial" | "space" | "inside";
type View = { scene: SceneId; space: string };

/** Where the walking route starts on the aerial photo (the path at the bottom right). */
const GATE: Pt = { x: 71, y: 99 };
/** Where the "Tonight" pill points on the aerial photo (top of the mandap). */
const TONIGHT_PIN: Pt = { x: 37.5, y: 51 };

/** Close-up photos. `pill`: where the event tag points. `door`: where the camera dives next. */
const SHOTS = {
  mandap: { src: team.url, pill: { x: 51.6, y: 30 }, door: { x: 44, y: 76 } },
  dining: { src: veranda.url, pill: { x: 41.5, y: 58 }, door: { x: 43.5, y: 65 } },
} satisfies Record<string, { src: string; pill: Pt; door: Pt }>;
type ShotId = keyof typeof SHOTS;

type Space = {
  id: string;
  name: L;
  kind: L;
  /** Centre of the space on the aerial photo. */
  at: Pt;
  /** Width of the highlight ring, in % of the photo width, and its width/height shape. */
  ring: number;
  shape: number;
  /** The close-up you land on, then the event-day photo after "See the event day". */
  shots: [ShotId, ShotId];
  free: number;
  /** Booked out of the next 8 weekends (the dots). */
  booked: number;
  guests: string;
  next: L;
  event: { name: L; when: L; readiness: number; guests: number; startLabel: L; start: string; due: number; tasksLeft: number };
};

// Sample data for illustration — replace with real spaces when ready.
const SPACES: Space[] = [
  {
    id: "lawn-a",
    name: { en: "Lawn A", hi: "लॉन A" },
    kind: { en: "Lawn · open sky", hi: "लॉन · खुला आसमान" },
    at: { x: 37.5, y: 58.5 },
    ring: 17,
    shape: 1.75,
    shots: ["mandap", "dining"],
    free: 3,
    booked: 5,
    guests: "800–1,000",
    next: { en: "Tonight", hi: "आज रात" },
    event: { name: { en: "Sharma wedding", hi: "शर्मा शादी" }, when: { en: "Tonight", hi: "आज रात" }, readiness: 72, guests: 450, startLabel: { en: "Baraat", hi: "बारात" }, start: "7:30 PM", due: 185000, tasksLeft: 6 },
  },
  {
    id: "hall",
    name: { en: "Banquet hall", hi: "बैंक्वेट हॉल" },
    kind: { en: "Hall · air-conditioned", hi: "हॉल · एसी" },
    at: { x: 69.5, y: 37.5 },
    ring: 32,
    shape: 3,
    shots: ["dining", "mandap"],
    free: 5,
    booked: 3,
    guests: "300–450",
    next: { en: "Sat · Reception", hi: "शनि · रिसेप्शन" },
    event: { name: { en: "Gupta reception", hi: "गुप्ता रिसेप्शन" }, when: { en: "Saturday", hi: "शनिवार" }, readiness: 40, guests: 320, startLabel: { en: "Entry", hi: "एंट्री" }, start: "8:00 PM", due: 95000, tasksLeft: 14 },
  },
  {
    id: "poolside",
    name: { en: "Poolside garden", hi: "पूलसाइड गार्डन" },
    kind: { en: "Garden · pool view", hi: "गार्डन · पूल के पास" },
    at: { x: 28.5, y: 45 },
    ring: 15,
    shape: 2.2,
    shots: ["mandap", "dining"],
    free: 4,
    booked: 4,
    guests: "150–250",
    next: { en: "Sun · Haldi", hi: "रवि · हल्दी" },
    event: { name: { en: "Verma Haldi", hi: "वर्मा हल्दी" }, when: { en: "Sunday", hi: "रविवार" }, readiness: 88, guests: 60, startLabel: { en: "Haldi", hi: "हल्दी" }, start: "11:00 AM", due: 0, tasksLeft: 2 },
  },
];

const photoOf = (v: View) => (v.scene === "aerial" ? aerial.url : SHOTS[spaceOf(v.space).shots[v.scene === "space" ? 0 : 1]].src);
const doorOf = (id: string) => SHOTS[spaceOf(id).shots[0]].door;
function spaceOf(id: string) {
  return SPACES.find((s) => s.id === id) ?? FIRST;
}

const FIRST = SPACES[0]!;

const PARENT: Record<SceneId, SceneId> = { aerial: "aerial", space: "aerial", inside: "space" };
const ZOOM = 2.8;

function useReducedMotion() {
  const [reduced, setReduced] = useState(false);
  useEffect(() => {
    const m = window.matchMedia("(prefers-reduced-motion: reduce)");
    const f = () => setReduced(m.matches);
    f();
    m.addEventListener("change", f);
    return () => m.removeEventListener("change", f);
  }, []);
  return reduced;
}

/** Photo sized like object-cover, so % positions inside it stay glued to the picture. */
function Stage({ src, children }: { src: string; children?: ReactNode }) {
  const imgRef = useRef<HTMLImageElement>(null);
  const [ratio, setRatio] = useState(16 / 9);
  const read = () => {
    const i = imgRef.current;
    if (i?.naturalWidth) setRatio(i.naturalWidth / i.naturalHeight);
  };
  useEffect(read, [src]);
  return (
    <div
      data-stage
      className="ef-drift relative flex-none"
      style={{ width: `max(100cqw, calc(100cqh * ${ratio}))`, height: `max(100cqh, calc(100cqw / ${ratio}))` }}
      onClick={(e) => {
        if (!import.meta.env.DEV || !e.altKey) return;
        const r = e.currentTarget.getBoundingClientRect();
        console.log(`[VenueJourney] { x: ${(((e.clientX - r.left) / r.width) * 100).toFixed(1)}, y: ${(((e.clientY - r.top) / r.height) * 100).toFixed(1)} }`);
      }}
    >
      <img ref={imgRef} src={src} alt="" draggable={false} onLoad={read} className="absolute inset-0 h-full w-full select-none object-cover" />
      {children}
    </div>
  );
}

function Pill({ children }: { children: ReactNode }) {
  return (
    <span className="inline-flex items-center gap-2 whitespace-nowrap rounded-full border border-border bg-background/70 px-3 py-1.5 text-xs font-semibold shadow-lg backdrop-blur-md">
      <span className="size-1.5 shrink-0 rounded-full bg-primary" aria-hidden />
      {children}
    </span>
  );
}

function Dots({ n, of = 8 }: { n: number; of?: number }) {
  return (
    <div className="mt-2 flex gap-1.5" aria-hidden>
      {Array.from({ length: of }, (_, i) => (
        <span key={i} className={`size-1.5 rounded-full ${i < n ? "bg-primary" : "bg-foreground/30"}`} />
      ))}
    </div>
  );
}

function Stat({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <dt className="text-xs text-foreground/60">{label}</dt>
      <dd className="mt-1 font-semibold">{value}</dd>
    </div>
  );
}

const cta = "inline-flex w-full items-center justify-center gap-2 rounded-full bg-primary px-6 py-3 text-sm font-semibold text-primary-foreground shadow-glow transition hover:brightness-110";

export function VenueJourney() {
  const t = useT();
  const tl = (l: L) => t(l.en, l.hi);
  const reduced = useReducedMotion();

  const [view, setView] = useState<View>({ scene: "aerial", space: FIRST.id });
  const [hover, setHover] = useState(FIRST.id);
  const [prev, setPrev] = useState<{ view: View; dir: "in" | "out"; origin: Pt } | null>(null);
  const [cardOpen, setCardOpen] = useState(false);
  const curRef = useRef<HTMLDivElement>(null);
  const prevRef = useRef<HTMLDivElement>(null);
  const busy = prev !== null;

  const space = spaceOf(view.scene === "aerial" ? hover : view.space);

  // Warm the cache so each dive lands on a loaded photo.
  useEffect(() => {
    [aerial.url, ...Object.values(SHOTS).map((s) => s.src)].forEach((src) => {
      const i = new Image();
      i.src = src;
    });
  }, []);

  const go = useCallback(
    (next: View, dir: "in" | "out", origin: Pt) => {
      if (prev) return;
      setCardOpen(false);
      setPrev({ view, dir, origin });
      setView(next);
    },
    [prev, view],
  );

  const dive = useCallback(() => {
    if (view.scene === "aerial") go({ scene: "space", space: space.id }, "in", space.at);
    else if (view.scene === "space") go({ scene: "inside", space: view.space }, "in", doorOf(view.space));
  }, [go, space, view]);

  const back = useCallback(
    (to?: SceneId) => {
      const target = to ?? PARENT[view.scene];
      if (target === view.scene) return;
      // Zoom out from the point in the parent photo that leads to where we were.
      go({ scene: target, space: view.space }, "out", target === "aerial" ? spaceOf(view.space).at : doorOf(view.space));
    },
    [go, view],
  );

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== "Escape") return;
      if (cardOpen) setCardOpen(false);
      else back();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [back, cardOpen]);

  // The camera move: runs before paint, so the new photo never flashes in.
  useLayoutEffect(() => {
    if (!prev) return;
    const outEl = prevRef.current;
    const inEl = curRef.current;
    if (!outEl || !inEl) {
      setPrev(null);
      return;
    }
    const originOn = (layer: HTMLElement, p: Pt) => {
      const L = layer.getBoundingClientRect();
      const S = layer.querySelector("[data-stage]")?.getBoundingClientRect() ?? L;
      return `${((S.left + (S.width * p.x) / 100 - L.left) / L.width) * 100}% ${((S.top + (S.height * p.y) / 100 - L.top) / L.height) * 100}%`;
    };
    const D = reduced ? 450 : 1500;
    const glide = "cubic-bezier(.7,0,.3,1)";
    let anims: Animation[];
    if (reduced) {
      anims = [
        outEl.animate([{ opacity: 1 }, { opacity: 0 }], { duration: D, fill: "forwards" }),
        inEl.animate([{ opacity: 0 }, { opacity: 1 }], { duration: D, fill: "both" }),
      ];
    } else if (prev.dir === "in") {
      outEl.style.transformOrigin = originOn(outEl, prev.origin);
      inEl.style.transformOrigin = "50% 50%";
      anims = [
        outEl.animate(
          [
            { transform: "scale(1)", opacity: 1, filter: "blur(0px)" },
            { transform: `scale(${ZOOM})`, opacity: 0, filter: "blur(10px)" },
          ],
          { duration: D, easing: glide, fill: "forwards" },
        ),
        inEl.animate(
          [
            { transform: "scale(1.25)", opacity: 0 },
            { transform: "scale(1)", opacity: 1 },
          ],
          { duration: D * 0.75, delay: D * 0.35, easing: "cubic-bezier(.16,1,.3,1)", fill: "both" },
        ),
      ];
    } else {
      inEl.style.transformOrigin = originOn(inEl, prev.origin);
      outEl.style.transformOrigin = "50% 50%";
      anims = [
        inEl.animate(
          [
            { transform: `scale(${ZOOM})`, opacity: 0, filter: "blur(10px)" },
            { transform: "scale(1)", opacity: 1, filter: "blur(0px)" },
          ],
          { duration: D, easing: glide, fill: "both" },
        ),
        outEl.animate(
          [
            { transform: "scale(1)", opacity: 1 },
            { transform: "scale(0.82)", opacity: 0 },
          ],
          { duration: D * 0.7, easing: "ease-in", fill: "forwards" },
        ),
      ];
    }
    let live = true;
    Promise.all(anims.map((a) => a.finished))
      .then(() => live && setPrev(null))
      .catch(() => {});
    return () => {
      live = false;
      anims.forEach((a) => a.cancel());
      inEl.style.transformOrigin = "";
    };
  }, [prev, reduced]);

  /* ---------- things drawn on the photo (they zoom with it) ---------- */

  function onPhoto(v: View, live: boolean) {
    if (v.scene === "aerial") {
      const active = spaceOf(live ? hover : v.space);
      const tonight = FIRST;
      const pin = TONIGHT_PIN;
      return (
        <div className={live ? "" : "pointer-events-none"}>
          <svg viewBox="0 0 100 100" preserveAspectRatio="none" className="pointer-events-none absolute inset-0 h-full w-full" aria-hidden>
            <path key={active.id + "-glow"} className="ef-route" pathLength={1} d={`M ${GATE.x} ${GATE.y} Q ${GATE.x} ${active.at.y} ${active.at.x} ${active.at.y}`} fill="none" stroke="var(--color-primary)" strokeOpacity={0.35} strokeWidth={9} strokeLinecap="round" vectorEffect="non-scaling-stroke" />
            <path key={active.id} className="ef-route" pathLength={1} d={`M ${GATE.x} ${GATE.y} Q ${GATE.x} ${active.at.y} ${active.at.x} ${active.at.y}`} fill="none" stroke="var(--color-primary)" strokeWidth={3} strokeLinecap="round" vectorEffect="non-scaling-stroke" />
          </svg>

          {/* "Tonight" pill with a leader line, like the reference's floating tag */}
          <div className="pointer-events-none absolute flex -translate-x-1/2 -translate-y-full flex-col items-center" style={{ left: `${pin.x}%`, top: `${pin.y}%` }}>
            <Pill>
              {tl(tonight.event.name)} <span className="font-normal text-foreground/60">· {tl(tonight.event.when)}</span>
            </Pill>
            <span className="h-10 w-px bg-foreground/60" />
            <span className="size-1.5 rounded-full bg-foreground" />
          </div>

          {SPACES.map((s) => {
            const on = s.id === active.id;
            return (
              <button
                key={s.id}
                type="button"
                tabIndex={live ? 0 : -1}
                aria-label={tl(s.name)}
                aria-pressed={on}
                onMouseEnter={() => live && setHover(s.id)}
                onFocus={() => live && setHover(s.id)}
                onClick={() => (on ? dive() : setHover(s.id))}
                className="group absolute -translate-x-1/2 -translate-y-1/2 outline-none"
                style={{ left: `${s.at.x}%`, top: `${s.at.y}%`, width: `${s.ring}%`, aspectRatio: String(s.shape) }}
              >
                <span className={`absolute inset-0 rounded-[50%] border-2 transition duration-500 ${on ? "border-primary bg-primary/30 opacity-100 shadow-[0_0_40px_var(--color-primary)]" : "border-foreground/70 bg-foreground/10 opacity-0 group-hover:opacity-70 group-focus-visible:opacity-70"}`} />
                {on && <span className="absolute inset-0 animate-ping rounded-[50%] border border-primary/70 [animation-duration:2.4s]" />}
                <span className={`absolute left-1/2 top-1/2 -translate-x-1/2 -translate-y-1/2 rounded-full transition ${on ? "size-4 bg-primary ring-4 ring-primary/30" : "size-2.5 bg-foreground"}`} />
                <span className={`absolute left-1/2 top-full mt-2 -translate-x-1/2 whitespace-nowrap rounded-lg bg-background/70 px-2.5 py-1 text-center backdrop-blur-md transition ${on ? "opacity-100" : "opacity-0"}`}>
                  <span className="block text-[11px] font-semibold text-accent">{t("Your space", "आपकी जगह")}</span>
                  <span className="block text-xs font-semibold">{tl(s.name)}</span>
                </span>
              </button>
            );
          })}
        </div>
      );
    }
    if (v.scene === "space") {
      const s = spaceOf(v.space);
      const pill = SHOTS[s.shots[0]].pill;
      return (
        <div className="pointer-events-none absolute flex -translate-x-1/2 -translate-y-full flex-col items-center" style={{ left: `${pill.x}%`, top: `${pill.y}%` }}>
          <Pill>
            {tl(s.event.name)} <span className="font-normal text-foreground/60">· {tl(s.event.when)}</span>
          </Pill>
          <span className="h-10 w-px bg-foreground/60" />
          <span className="size-1.5 rounded-full bg-foreground" />
        </div>
      );
    }
    return null;
  }

  /* ---------- UI on top of the screen (fades out while the camera moves) ---------- */

  const ev = space.event;
  const backBtn = (
    <button type="button" onClick={() => back()} aria-label={t("Back", "वापस")} className="grid size-10 place-items-center rounded-full border border-border bg-background/60 backdrop-blur-md transition hover:bg-background/80">
      <ArrowLeft size={18} />
    </button>
  );

  let ui: ReactNode;
  if (view.scene === "aerial") {
    ui = (
      <div className="mx-auto grid h-full max-w-7xl items-end gap-6 px-5 pb-10 pt-28 lg:grid-cols-[1fr_380px] lg:pb-14">
        <div className="pointer-events-auto max-w-2xl">
          <h1 className="text-display">{t("Your whole venue, in one phone", "पूरा वेन्यू, एक फ़ोन में")}</h1>
          <p className="mt-4 max-w-xl text-foreground/85 md:text-lg">{t("Pick a space on the map and walk through an event day, the way EventFlow shows it.", "नक्शे पर जगह चुनें और देखें कि EventFlow में इवेंट का दिन कैसा दिखता है।")}</p>
          <div className="mt-6 flex flex-wrap gap-3">
            <DemoButton />
            <AppButton />
          </div>
          <p className="mt-5 text-[11px] text-foreground/60">{t("Sample venue and data for illustration.", "उदाहरण के लिए नमूना वेन्यू और डेटा।")}</p>
        </div>
        <aside aria-label={t("Selected space", "चुनी गई जगह")} className="glass-card pointer-events-auto w-full p-5 shadow-2xl lg:p-6">
          <div key={space.id} className="animate-in fade-in slide-in-from-bottom-2 duration-500">
            <p className="eyebrow">
              {tl(space.name)} <span className="font-normal normal-case tracking-normal text-foreground/50">· Vrindavan Vatika</span>
            </p>
            <p className="mt-2 text-sm text-foreground/80">{t("Pick a space", "जगह चुनें")}</p>
            <p className="mt-1 font-display text-6xl leading-none tabular-nums lg:text-7xl">{String(space.free).padStart(2, "0")}</p>
            <p className="mt-2 flex items-center gap-1.5 text-xs text-foreground/70">
              <span className="size-1.5 rounded-full bg-primary" aria-hidden />
              {t("dates still free this month", "इस महीने खाली तारीखें")}
            </p>
            <p className="mt-4 hidden font-semibold sm:block">{tl(space.kind)}</p>
            <div className="hidden sm:block">
              <Dots n={space.booked} />
            </div>
            <dl className="mt-5 hidden grid-cols-3 gap-2 border-t border-border pt-4 text-xs sm:grid">
              <Stat label={t("Guests", "मेहमान")} value={space.guests} />
              <Stat label={t("Next", "अगला")} value={tl(space.next)} />
              <Stat label={t("Rate", "रेट")} value={t("Ask us", "पूछें")} />
            </dl>
          </div>
          <button type="button" onClick={dive} className={`${cta} mt-5`}>
            {t(`Walk onto ${space.name.en}`, `${space.name.hi} पर चलें`)} <ArrowRight size={16} />
          </button>
        </aside>
      </div>
    );
  } else if (view.scene === "space") {
    ui = (
      <>
        <div className="pointer-events-auto absolute left-5 top-24 md:left-8">{backBtn}</div>
        {cardOpen ? (
          <div className="absolute inset-x-5 bottom-8 md:inset-x-auto md:left-8 md:w-[380px]">
            <div className="glass-card pointer-events-auto relative p-6 shadow-2xl animate-in fade-in zoom-in-95 slide-in-from-bottom-4 duration-500">
              <button type="button" onClick={() => setCardOpen(false)} aria-label={t("Close", "बंद करें")} className="absolute right-4 top-4 grid size-7 place-items-center rounded-full bg-background/40 hover:bg-background/70">
                <X size={14} />
              </button>
              <p className="eyebrow">
                {tl(space.name)} <span className="font-normal normal-case tracking-normal text-foreground/50">· {tl(ev.when)}</span>
              </p>
              <p className="mt-2 text-sm text-foreground/80">{t("Event readiness", "इवेंट की तैयारी")}</p>
              <p className="mt-1 font-display text-7xl leading-none tabular-nums">{ev.readiness}%</p>
              <div className="mt-3 h-1.5 rounded-full bg-background/50">
                <div className="h-full rounded-full bg-primary transition-[width] duration-1000" style={{ width: `${ev.readiness}%` }} />
              </div>
              <p className="mt-4 font-semibold">
                {tl(ev.name)} · {tl(space.name)}
              </p>
              <p className="mt-1 flex items-center gap-1.5 text-xs text-foreground/70">
                <span className="size-1.5 rounded-full bg-primary" aria-hidden />
                {t(`${ev.tasksLeft} tasks left`, `${ev.tasksLeft} काम बाकी`)}
              </p>
              <dl className="mt-5 grid grid-cols-3 gap-2 border-t border-border pt-4 text-xs">
                <Stat label={t("Guests", "मेहमान")} value={String(ev.guests)} />
                <Stat label={tl(ev.startLabel)} value={ev.start} />
                <Stat label={t("Due", "बाकी")} value={ev.due ? formatINR(ev.due) : t("Paid", "चुकता")} />
              </dl>
              <button type="button" onClick={dive} className={`${cta} mt-5`}>
                {t("See the event day", "इवेंट का दिन देखें")} <ArrowRight size={16} />
              </button>
            </div>
          </div>
        ) : (
          <div className="absolute inset-x-0 bottom-10 flex justify-center px-5">
            <button type="button" onClick={() => setCardOpen(true)} className="pointer-events-auto inline-flex items-center gap-2 rounded-full bg-primary px-6 py-3 text-sm font-semibold text-primary-foreground shadow-glow transition hover:brightness-110 animate-in fade-in slide-in-from-bottom-2 duration-500">
              {t(`Open ${ev.name.en}`, `${ev.name.hi} खोलें`)} <ArrowUp size={16} />
            </button>
          </div>
        )}
        <p className="eyebrow absolute bottom-4 left-5 hidden !text-foreground/70 md:left-8 md:block">
          {tl(space.name)} · {tl(space.kind)}
        </p>
      </>
    );
  } else {
    const tasks = [
      { icon: Check, cls: "text-emerald-300", en: "Stage lights · Done", hi: "स्टेज लाइट · हो गया" },
      { icon: Loader, cls: "text-accent", en: "Flower gate · In progress", hi: "फूलों का गेट · चल रहा है" },
      { icon: CircleAlert, cls: "text-primary", en: "Generator · Stuck — needs diesel", hi: "जनरेटर · अटका — डीज़ल चाहिए" },
    ];
    ui = (
      <>
        <div className="pointer-events-auto absolute left-5 top-24 flex items-center gap-3 md:left-8">
          {backBtn}
          <div className="rounded-2xl border border-border bg-background/65 px-4 py-2 backdrop-blur-md animate-in fade-in slide-in-from-left-2 duration-500">
            <p className="flex items-center gap-2 text-sm font-semibold">
              <span className="size-2 rounded-full bg-primary" aria-hidden />
              {tl(ev.name)} · {tl(space.name)}
            </p>
            <p className="text-[11px] text-foreground/70">
              {t(`${ev.guests} guests · ${ev.readiness}% ready · ${ev.tasksLeft} tasks left`, `${ev.guests} मेहमान · ${ev.readiness}% तैयार · ${ev.tasksLeft} काम बाकी`)}
            </p>
          </div>
        </div>
        <div className="absolute bottom-8 right-5 flex flex-col items-end gap-2 md:right-8">
          <ul className="flex flex-col items-end gap-2">
            {tasks.map((k, i) => (
              <li key={k.en} className="flex items-center gap-2 rounded-full border border-border bg-background/70 px-3.5 py-2 text-xs font-semibold backdrop-blur-md animate-in fade-in slide-in-from-right-4 fill-mode-both" style={{ animationDelay: `${200 + i * 140}ms`, animationDuration: "600ms" }}>
                <k.icon size={14} className={k.cls} aria-hidden />
                {t(k.en, k.hi)}
              </li>
            ))}
          </ul>
          <button type="button" onClick={() => back("aerial")} className="pointer-events-auto mt-2 inline-flex items-center gap-2 rounded-full border border-foreground/30 bg-background/40 px-5 py-2.5 text-sm font-semibold backdrop-blur-md transition hover:bg-background/60">
            <ArrowLeft size={15} /> {t("Back to the venue", "वेन्यू पर वापस")}
          </button>
        </div>
        <p className="eyebrow absolute bottom-4 left-5 hidden !text-foreground/70 md:left-8 md:block">
          {tl(space.name)} · {t("Event day", "इवेंट का दिन")}
        </p>
      </>
    );
  }

  const sceneName = { aerial: t("Venue map", "वेन्यू का नक्शा"), space: tl(space.name), inside: t("Event day", "इवेंट का दिन") }[view.scene];

  const layer = (v: View, ref: RefObject<HTMLDivElement | null>, live: boolean, z: number) => (
    <div key={v.scene} ref={ref} className="absolute inset-0 flex items-center justify-center overflow-hidden will-change-transform" style={{ zIndex: z }} aria-hidden={!live || v.scene !== "aerial"}>
      <Stage src={photoOf(v)}>{onPhoto(v, live)}</Stage>
    </div>
  );

  return (
    <section aria-label={t("Walk through a venue", "वेन्यू की सैर")} className="relative isolate h-[100svh] min-h-[680px] overflow-hidden bg-background">
      <div className="absolute inset-0" style={{ containerType: "size" }}>
        {prev && layer(prev.view, prevRef, false, prev.dir === "in" ? 2 : 1)}
        {layer(view, curRef, !busy, prev?.dir === "in" ? 1 : 2)}
      </div>
      {/* Legibility shades */}
      <div className="pointer-events-none absolute inset-0 z-[3] shade-bottom" />
      <div className="pointer-events-none absolute inset-x-0 top-0 z-[3] h-40 bg-gradient-to-b from-background/60 to-transparent" />
      <div className="pointer-events-none absolute inset-y-0 left-0 z-[3] w-2/3 bg-gradient-to-r from-background/50 to-transparent" />

      <div className={`pointer-events-none absolute inset-0 z-10 transition-opacity ${busy ? "opacity-0 duration-300" : "opacity-100 delay-100 duration-500"}`} inert={busy || undefined}>
        {ui}
      </div>
      <p className="sr-only" aria-live="polite">
        {sceneName}
      </p>
    </section>
  );
}
