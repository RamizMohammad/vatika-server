import { useState, type ReactNode } from "react";
import { AlertTriangle, Camera, Check, CircleDot, Clock, IndianRupee, Send } from "lucide-react";
import { useT } from "@/lib/i18n";
import { formatINR } from "@/lib/site";
import team from "@/assets/team-prep.jpg.asset.json";

/*
 * "What EventFlow does": pick one of the four jobs, the phone shows that screen.
 * The screens are drawn in HTML from sample data so they stay sharp and translate.
 */

type Tab = "bookings" | "hisaab" | "day" | "family";
type T = (en: string, hi: string) => string;

const TABS: { id: Tab; en: [string, string]; hi: [string, string] }[] = [
  { id: "bookings", en: ["Bookings and calendar", "Every hall, lawn and room on one calendar that refuses double bookings."], hi: ["बुकिंग और कैलेंडर", "हर हॉल, लॉन और कमरा एक कैलेंडर पर, जो डबल बुकिंग होने ही नहीं देता।"] },
  { id: "hisaab", en: ["Bills, payments and Hisaab", "GST bills, receipts on WhatsApp and a daily Hisaab of every rupee."], hi: ["बिल, पेमेंट और हिसाब", "GST बिल, WhatsApp पर रसीद और हर रुपये का रोज़ का हिसाब।"] },
  { id: "day", en: ["The event day", "One task list for the team: who does what, by when, with photo proof."], hi: ["इवेंट का दिन", "टीम के लिए एक काम की सूची: कौन, क्या, कब तक, फ़ोटो सबूत के साथ।"] },
  { id: "family", en: ["The family's app", "The family watches their celebration getting ready, without calling you every hour."], hi: ["परिवार का ऐप", "परिवार अपने समारोह की तैयारी देखता है, बिना हर घंटे फ़ोन किए।"] },
];

function Bar({ value, tone = "bg-primary" }: { value: number; tone?: string }) {
  return (
    <div className="h-1.5 rounded-full bg-ink/10">
      <div className={`h-full rounded-full ${tone}`} style={{ width: `${value}%` }} />
    </div>
  );
}

function ScreenTop({ title, sub }: { title: string; sub: string }) {
  return (
    <div className="border-b border-ink/10 px-4 pb-3 pt-1">
      <p className="text-[11px] text-ink/55">{sub}</p>
      <p className="font-display text-xl leading-tight">{title}</p>
    </div>
  );
}

function BookingsScreen({ t }: { t: T }) {
  const booked = new Set([5, 6, 12, 13, 14, 19, 20, 26, 27]);
  // December 2026 starts on a Tuesday; the week starts on Monday.
  const cells: (number | null)[] = [null, ...Array.from({ length: 31 }, (_, i) => i + 1)];
  const week = t("M T W T F S S", "सो मं बु गु शु श र").split(" ");
  return (
    <>
      <ScreenTop sub={t("Lawn A", "लॉन A")} title={t("December 2026", "दिसंबर 2026")} />
      <div className="px-3 pt-3">
        <div className="grid grid-cols-7 gap-1 text-center text-[10px] text-ink/50">
          {week.map((d, i) => (
            <span key={i}>{d}</span>
          ))}
        </div>
        <div className="mt-1 grid grid-cols-7 gap-1 text-center text-[11px]">
          {cells.map((d, i) =>
            d === null ? (
              <span key={i} />
            ) : (
              <span
                key={i}
                className={`grid aspect-square place-items-center rounded-md ${booked.has(d) ? "bg-primary font-semibold text-primary-foreground" : d === 21 ? "border border-dashed border-ink/40" : "text-ink/75"} ${d === 12 ? "ring-2 ring-sindoor ring-offset-1 ring-offset-paper" : ""}`}
              >
                {d}
              </span>
            ),
          )}
        </div>
      </div>
      <div className="mx-3 mt-3 rounded-xl bg-ink/[0.05] p-3">
        <p className="text-[11px] text-ink/55">{t("12 Dec, tonight", "12 दिसंबर, आज रात")}</p>
        <p className="font-semibold">{t("Sharma wedding", "शर्मा शादी")}</p>
        <p className="text-xs text-ink/65">{t("450 guests · Mehendi, Haldi, Wedding", "450 मेहमान · मेहंदी, हल्दी, शादी")}</p>
      </div>
      <div className="mx-3 mt-2 flex gap-2 rounded-xl bg-sindoor/10 p-3 text-xs text-sindoor">
        <AlertTriangle size={15} className="mt-0.5 shrink-0" aria-hidden />
        <p>{t("Lawn A is already booked on 14 Dec. Pick another space or date.", "14 दिसंबर को लॉन A पहले से बुक है। दूसरी जगह या तारीख चुनें।")}</p>
      </div>
    </>
  );
}

function HisaabScreen({ t }: { t: T }) {
  const rows: { en: string; hi: string; how: string; amt: number }[] = [
    { en: "Advance · Sharma", hi: "एडवांस · शर्मा", how: "UPI", amt: 50000 },
    { en: "Flowers · Ramesh", hi: "फूल · रमेश", how: t("Cash", "नकद"), amt: -18000 },
    { en: "Staff pay", hi: "स्टाफ़ वेतन", how: t("Cash", "नकद"), amt: -12500 },
    { en: "Balance · Gupta", hi: "बाकी · गुप्ता", how: t("Bank", "बैंक"), amt: 40000 },
  ];
  return (
    <>
      <ScreenTop sub={t("Today, 12 Dec", "आज, 12 दिसंबर")} title={t("Hisaab", "हिसाब")} />
      <div className="px-4 pt-4">
        <p className="text-[11px] text-ink/55">{t("Cash in hand", "हाथ में नकद")}</p>
        <p className="font-display text-4xl leading-none">{formatINR(124500)}</p>
      </div>
      <ul className="mt-3 divide-y divide-ink/10 px-4">
        {rows.map((r) => (
          <li key={r.en} className="flex items-center justify-between py-2.5 text-sm">
            <span>
              <span className="block font-medium">{t(r.en, r.hi)}</span>
              <span className="text-[11px] text-ink/55">{r.how}</span>
            </span>
            <span className={`font-semibold tabular-nums ${r.amt > 0 ? "text-[oklch(0.5_0.12_140)]" : "text-sindoor"}`}>
              {r.amt > 0 ? "+" : "−"}
              {formatINR(Math.abs(r.amt))}
            </span>
          </li>
        ))}
      </ul>
      <div className="mx-4 mt-2 flex items-center justify-center gap-2 rounded-full bg-[oklch(0.62_0.15_150)] py-2.5 text-sm font-semibold text-white">
        <Send size={14} aria-hidden />
        {t("Send GST bill on WhatsApp", "GST बिल WhatsApp पर भेजें")}
      </div>
    </>
  );
}

function DayScreen({ t }: { t: T }) {
  const tasks: { en: string; hi: string; state: "done" | "doing" | "stuck" | "todo"; who: string }[] = [
    { en: "Stage lights", hi: "स्टेज लाइट", state: "done", who: "Raju" },
    { en: "Flower gate", hi: "फूलों का गेट", state: "doing", who: "Sunita" },
    { en: "Generator", hi: "जनरेटर", state: "stuck", who: "Mohan" },
    { en: "Welcome drinks, 6:30 PM", hi: "वेलकम ड्रिंक, 6:30 PM", state: "todo", who: "Imran" },
  ];
  const badge = {
    done: { icon: Check, cls: "bg-[oklch(0.72_0.12_125/20%)] text-[oklch(0.45_0.1_130)]", en: "Done", hi: "हो गया" },
    doing: { icon: CircleDot, cls: "bg-primary/20 text-[oklch(0.5_0.12_65)]", en: "Working", hi: "चल रहा" },
    stuck: { icon: AlertTriangle, cls: "bg-sindoor/15 text-sindoor", en: "Stuck", hi: "अटका" },
    todo: { icon: Clock, cls: "bg-ink/10 text-ink/60", en: "Later", hi: "बाद में" },
  } as const;
  return (
    <>
      <ScreenTop sub={t("Sharma wedding · Lawn A", "शर्मा शादी · लॉन A")} title={t("Today's work", "आज का काम")} />
      <div className="px-4 pt-3">
        <div className="flex items-baseline justify-between text-xs">
          <span className="text-ink/60">{t("Ready", "तैयार")}</span>
          <span className="font-display text-2xl">72%</span>
        </div>
        <Bar value={72} />
      </div>
      <ul className="mt-3 space-y-2 px-3">
        {tasks.map((k) => {
          const b = badge[k.state];
          return (
            <li key={k.en} className="rounded-xl bg-ink/[0.05] p-3">
              <div className="flex items-center justify-between gap-2">
                <p className="text-sm font-semibold">{t(k.en, k.hi)}</p>
                <span className={`inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[10px] font-semibold ${b.cls}`}>
                  <b.icon size={11} aria-hidden />
                  {t(b.en, b.hi)}
                </span>
              </div>
              <p className="mt-0.5 flex items-center gap-1 text-[11px] text-ink/55">
                {k.state === "done" && <Camera size={11} aria-hidden />}
                {k.state === "stuck" ? t(`${k.who}: needs diesel`, `${k.who}: डीज़ल चाहिए`) : k.state === "done" ? t(`${k.who} added a photo`, `${k.who} ने फ़ोटो डाली`) : k.who}
              </p>
            </li>
          );
        })}
      </ul>
    </>
  );
}

function FamilyScreen({ t }: { t: T }) {
  const teams: [string, string, number][] = [
    ["Decor", "सजावट", 80],
    ["Catering", "खाना", 60],
    ["Lights", "लाइट", 90],
  ];
  return (
    <>
      <ScreenTop sub={t("Sharma family", "शर्मा परिवार")} title={t("Your wedding", "आपकी शादी")} />
      <div className="px-4 pt-4 text-center">
        <p className="font-display text-5xl leading-none text-sindoor">3</p>
        <p className="text-xs text-ink/60">{t("days to go", "दिन बाकी")}</p>
      </div>
      <ul className="mt-4 space-y-2.5 px-4 text-xs">
        {teams.map(([en, hi, v]) => (
          <li key={en}>
            <div className="mb-1 flex justify-between">
              <span>{t(en, hi)}</span>
              <span className="text-ink/55">{v}%</span>
            </div>
            <Bar value={v} />
          </li>
        ))}
      </ul>
      <figure className="mx-3 mt-4 overflow-hidden rounded-xl">
        <img src={team.url} alt={t("Marigold garlands going up on the mandap", "मंडप पर गेंदे की माला लगाई जा रही है")} className="h-28 w-full object-cover" loading="lazy" />
        <figcaption className="bg-ink/[0.05] px-3 py-1.5 text-[11px] text-ink/60">{t("Mandap, approved by the venue", "मंडप, वेन्यू ने मंज़ूर किया")}</figcaption>
      </figure>
    </>
  );
}

function Phone({ children }: { children: ReactNode }) {
  return (
    <div className="relative mx-auto w-[300px] rounded-[2.75rem] bg-[oklch(0.17_0.03_155)] p-3 shadow-[0_50px_100px_-30px_oklch(0_0_0/70%),inset_0_0_0_1px_oklch(1_0_0/8%)]">
      <div className="relative h-[600px] overflow-hidden rounded-[2.1rem] bg-paper text-ink">
        <div className="flex items-center justify-between px-6 pb-2 pt-3 text-[11px] font-semibold">
          <span>9:41</span>
          <span className="h-5 w-20 rounded-full bg-[oklch(0.17_0.03_155)]" aria-hidden />
          <span className="flex items-center gap-1">
            <IndianRupee size={10} aria-hidden />
            EF
          </span>
        </div>
        {children}
      </div>
    </div>
  );
}

export function PhoneDemo() {
  const t = useT();
  const [tab, setTab] = useState<Tab>("bookings");
  const screens: Record<Tab, ReactNode> = {
    bookings: <BookingsScreen t={t} />,
    hisaab: <HisaabScreen t={t} />,
    day: <DayScreen t={t} />,
    family: <FamilyScreen t={t} />,
  };
  return (
    <div className="grid items-center gap-12 lg:grid-cols-[1fr_360px] lg:gap-20">
      <div role="tablist" aria-label={t("What EventFlow does", "EventFlow क्या करता है")} aria-orientation="vertical" className="flex flex-col">
        {TABS.map((x) => {
          const on = x.id === tab;
          const [h, d] = t("en", "hi") === "en" ? x.en : x.hi;
          return (
            <button
              key={x.id}
              type="button"
              role="tab"
              id={`tab-${x.id}`}
              aria-selected={on}
              aria-controls="phone-screen"
              onClick={() => setTab(x.id)}
              className={`group relative border-t border-border py-6 pl-6 text-left transition last:border-b ${on ? "" : "opacity-60 hover:opacity-100"}`}
            >
              <span className={`absolute left-0 top-6 bottom-6 w-1 rounded-full transition ${on ? "bg-primary" : "bg-transparent group-hover:bg-foreground/30"}`} aria-hidden />
              <span className="block font-display text-[clamp(1.6rem,2.6vw,2.25rem)] leading-tight">{h}</span>
              <span className={`mt-1 block max-w-md text-muted-foreground transition-all ${on ? "" : "lg:hidden"}`}>{d}</span>
            </button>
          );
        })}
      </div>
      <div id="phone-screen" role="tabpanel" aria-labelledby={`tab-${tab}`}>
        <Phone>
          <div key={tab} className="animate-in fade-in slide-in-from-bottom-3 duration-300">
            {screens[tab]}
          </div>
        </Phone>
      </div>
    </div>
  );
}
