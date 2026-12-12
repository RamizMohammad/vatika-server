import { createFileRoute, Link } from "@tanstack/react-router";
import { useT } from "@/lib/i18n";
import { pageHead } from "@/lib/seo";
import { whatsappLink } from "@/lib/site";
import { CtaBand } from "@/components/site/Cta";
import { Faq, MAIN_FAQ, faqJsonLd } from "@/components/site/Faq";
import { PhoneDemo } from "@/components/site/PhoneDemo";
import { VenueJourney } from "@/components/site/VenueJourney";
import aerial from "@/assets/venue-aerial.jpg.asset.json";
import team from "@/assets/team-prep.jpg.asset.json";
import family from "@/assets/family.jpg.asset.json";

const HOME_FAQ = MAIN_FAQ.slice(0, 8);

export const Route = createFileRoute("/")({
  head: () => ({
    ...pageHead("/", "Run your whole venue from one phone", "Bookings, bills, Hisaab, staff tasks and a family app for wedding and banquet venues in India. English and Hindi."),
    scripts: [{ type: "application/ld+json", children: faqJsonLd(HOME_FAQ) }],
  }),
  component: Home,
});

type Row = { date: string; en: string; hi: string; amt: string; struck?: boolean; noteEn?: string; noteHi?: string };

/** "The problem today", shown as it really looks: a page from the venue's booking register. */
function Register() {
  const t = useT();
  const rows: Row[] = [
    { date: "12/12", en: "Lawn A — Sharma shaadi, 450 log", hi: "लॉन A — शर्मा शादी, 450 लोग", amt: "50,000" },
    { date: "12/12", en: "Lawn A — Mehta ji", hi: "लॉन A — मेहता जी", amt: "20,000", struck: true, noteEn: "already booked!!", noteHi: "पहले से बुक!!" },
    { date: "14/12", en: "Hall — Gupta reception", hi: "हॉल — गुप्ता रिसेप्शन", amt: "25,000 ?", noteEn: "who took it?", noteHi: "किसने लिया?" },
    { date: "15/12", en: "Haldi — Verma, call back", hi: "हल्दी — वर्मा, फ़ोन करना", amt: "—" },
    { date: "", en: "Generator diesel — tell Raju (sent on group)", hi: "जनरेटर डीज़ल — राजू को बोलो (ग्रुप पर भेजा)", amt: "" },
  ];
  return (
    <section className="mx-auto grid max-w-7xl items-center gap-14 px-5 py-24 md:py-32 lg:grid-cols-[1fr_1.15fr] lg:gap-20">
      <div>
        <h2 className="text-title">{t("Most venues still run on one register and a dozen WhatsApp groups", "ज़्यादातर वेन्यू आज भी एक रजिस्टर और दर्जन भर WhatsApp ग्रुप से चलते हैं")}</h2>
        <p className="mt-6 max-w-lg text-lg text-muted-foreground">
          {t(
            "Only one person can read it. The same lawn gets promised to two families. Nobody remembers who took the advance. And on the day, the generator message is lost somewhere in a group chat.",
            "उसे बस एक आदमी पढ़ पाता है। एक ही लॉन दो परिवारों को बुक हो जाता है। किसी को याद नहीं कि एडवांस किसने लिया। और शादी के दिन, जनरेटर वाला मैसेज किसी ग्रुप में खो जाता है।",
          )}
        </p>
        <p className="mt-6 max-w-lg text-lg">{t("EventFlow keeps all of it in one place, on every phone that needs it.", "EventFlow यह सब एक जगह रखता है, हर उस फ़ोन पर जिसे ज़रूरत है।")}</p>
      </div>

      <figure className="relative mx-auto w-full max-w-xl -rotate-[1.5deg]" aria-label={t("A page from a venue booking register", "वेन्यू के बुकिंग रजिस्टर का एक पन्ना")}>
        <div className="ledger-page overflow-hidden rounded-r-xl rounded-l-sm border-l-[14px] border-l-[oklch(0.47_0.17_22)] font-hand shadow-[0_40px_70px_-25px_oklch(0_0_0/70%)]">
          <p className="flex h-14 items-end justify-between px-5 pb-2 pl-[5rem] text-xl font-bold">
            <span>{t("Bookings — December", "बुकिंग — दिसंबर")}</span>
            <span className="text-base font-normal text-ink/60">₹</span>
          </p>
          <ul>
            {rows.map((r, i) => (
              <li key={i} className="relative grid h-10 grid-cols-[4.25rem_1fr_auto] items-center gap-3 pr-5 text-[1.05rem] leading-10">
                <span className="pl-3 text-ink/70">{r.date}</span>
                <span className={`truncate ${r.struck ? "text-ink/55 line-through decoration-sindoor decoration-2" : ""}`}>{t(r.en, r.hi)}</span>
                <span className={`tabular-nums ${r.struck ? "text-ink/45 line-through decoration-sindoor" : ""}`}>{r.amt}</span>
                {r.noteEn && r.noteHi && (
                  <span className="pointer-events-none absolute -top-3 right-4 rotate-[-4deg] text-base font-bold text-sindoor">{t(r.noteEn, r.noteHi)}</span>
                )}
              </li>
            ))}
            <li className="h-10" aria-hidden />
            <li className="h-10" aria-hidden />
          </ul>
        </div>
      </figure>
    </section>
  );
}

function Steps() {
  const t = useT();
  const steps = [
    [t("Loopax sets up your venue", "Loopax आपका वेन्यू सेट करता है"), t("No sign-up forms. We create your venue in EventFlow and train you and your manager.", "कोई साइन-अप फ़ॉर्म नहीं। हम EventFlow में आपका वेन्यू बनाते हैं और आपको व मैनेजर को सिखाते हैं।")],
    [t("You add spaces, team and bookings", "आप जगहें, टीम और बुकिंग जोड़ते हैं"), t("Halls, lawns, rooms, your staff, and the bookings already in your register.", "हॉल, लॉन, कमरे, आपका स्टाफ़, और रजिस्टर में पहले से लिखी बुकिंग।")],
    [t("Staff and families get a code", "स्टाफ़ और परिवार को कोड मिलता है"), t("They type it into the app once and see exactly their part, nothing more.", "वे ऐप में एक बार कोड डालते हैं और सिर्फ़ अपना हिस्सा देखते हैं।")],
  ] as const;
  return (
    <section className="border-y border-border bg-muted">
      <div className="mx-auto max-w-7xl px-5 py-24 md:py-32">
        <h2 className="text-title max-w-2xl">{t("Three steps and you are live", "तीन कदम और आप शुरू")}</h2>
        <ol className="relative mt-16 grid gap-12 md:grid-cols-3 md:gap-10">
          <span className="garland absolute left-7 right-[calc(33%-1.75rem)] top-7 hidden h-4 -translate-y-1/2 md:block" aria-hidden />
          {steps.map(([h, d], i) => (
            <li key={h} className="relative">
              <span className="relative grid size-14 place-items-center rounded-full bg-primary font-display text-2xl text-primary-foreground ring-8 ring-muted">{i + 1}</span>
              <h3 className="mt-6 text-2xl leading-snug md:text-3xl">{h}</h3>
              <p className="mt-3 max-w-sm text-muted-foreground">{d}</p>
            </li>
          ))}
        </ol>
      </div>
    </section>
  );
}

function Roles() {
  const t = useT();
  const card = "group relative isolate flex flex-col justify-end overflow-hidden rounded-[1.75rem] p-7 md:p-9";
  const img = "absolute inset-0 -z-10 h-full w-full object-cover transition duration-[1.2s] ease-out group-hover:scale-[1.04]";
  const link = "mt-4 inline-block font-semibold text-accent underline-offset-4 group-hover:underline";
  return (
    <section className="mx-auto max-w-7xl px-5 py-24 md:py-32">
      <h2 className="text-title max-w-3xl">{t("One app. Everyone sees only their part.", "एक ऐप। हर कोई सिर्फ़ अपना हिस्सा देखता है।")}</h2>
      <div className="mt-14 grid gap-5 md:grid-cols-[1.25fr_1fr] md:grid-rows-2">
        <Link to="/features" className={`${card} min-h-[460px] md:row-span-2 md:min-h-[640px]`}>
          <img src={aerial.url} alt="" loading="lazy" className={img} />
          <div className="shade-bottom absolute inset-0 -z-10" />
          <h3 className="text-4xl md:text-5xl">{t("Owner, manager, accountant", "मालिक, मैनेजर, अकाउंटेंट")}</h3>
          <p className="mt-3 max-w-md text-foreground/85">{t("Calendar, bookings, bills, Hisaab, reports and the whole team. You decide who gets to see money.", "कैलेंडर, बुकिंग, बिल, हिसाब, रिपोर्ट और पूरी टीम। पैसा कौन देखे, यह आप तय करते हैं।")}</p>
          <span className={link}>{t("See every feature", "सारी सुविधाएँ देखें")}</span>
        </Link>
        <Link to="/workers" className={`${card} min-h-[300px]`}>
          <img src={team.url} alt="" loading="lazy" className={img} />
          <div className="shade-bottom absolute inset-0 -z-10" />
          <h3 className="text-3xl">{t("Workers", "कर्मचारी")}</h3>
          <p className="mt-2 max-w-sm text-foreground/85">{t("Today's work in big buttons: Start, Done, add a photo, or tap \"I am stuck\".", "आज का काम बड़े बटनों में: शुरू, हो गया, फ़ोटो डालें, या \"मैं अटका हूँ\" दबाएँ।")}</p>
          <span className={link}>{t("How workers use it", "कर्मचारी कैसे चलाते हैं")}</span>
        </Link>
        <Link to="/families" className={`${card} min-h-[300px]`}>
          <img src={family.url} alt="" loading="lazy" className={img} />
          <div className="shade-bottom absolute inset-0 -z-10" />
          <h3 className="text-3xl">{t("The family", "परिवार")}</h3>
          <p className="mt-2 max-w-sm text-foreground/85">{t("A countdown, progress for each team, approved photos and the plan for every function.", "उलटी गिनती, हर टीम की तैयारी, मंज़ूर फ़ोटो और हर रस्म का कार्यक्रम।")}</p>
          <span className={link}>{t("How families use it", "परिवार कैसे चलाते हैं")}</span>
        </Link>
      </div>
    </section>
  );
}

function Home() {
  const t = useT();
  return (
    <>
      <VenueJourney />

      <Register />

      <section className="mx-auto max-w-7xl px-5 pb-24 md:pb-32">
        <h2 className="text-title max-w-3xl">{t("Four jobs, done properly", "चार काम, ठीक से")}</h2>
        <p className="mt-5 max-w-2xl text-lg text-muted-foreground">{t("Tap one to see the screen your team will use. Every screen works in English and Hindi, on any Android phone.", "एक चुनें और देखें कि आपकी टीम कौन सी स्क्रीन चलाएगी। हर स्क्रीन अंग्रेज़ी और हिंदी में है, किसी भी Android फ़ोन पर।")}</p>
        <div className="mt-14">
          <PhoneDemo />
        </div>
      </section>

      <Steps />

      <Roles />

      <section className="border-y border-border">
        <figure className="mx-auto max-w-5xl px-5 py-24 text-center md:py-32">
          <p className="eyebrow">{t("First venue on EventFlow: Vrindavan Vatika", "EventFlow पर पहला वेन्यू: वृंदावन वाटिका")}</p>
          <blockquote className="mt-6 font-display text-[clamp(2rem,4vw,3.25rem)] leading-[1.12]">
            “{t("Placeholder: a line from the Vrindavan Vatika owner about life after the register goes here.", "प्लेसहोल्डर: रजिस्टर के बाद के बदलाव पर वृंदावन वाटिका के मालिक की एक पंक्ति यहाँ आएगी।")}”
          </blockquote>
          <figcaption className="mt-6 text-muted-foreground">[{t("Owner name", "मालिक का नाम")}], Vrindavan Vatika</figcaption>
        </figure>
      </section>

      <section className="mx-auto grid max-w-7xl gap-12 px-5 py-24 md:py-32 lg:grid-cols-[1fr_1.5fr] lg:gap-20">
        <div>
          <h2 className="text-title">{t("Questions owners ask", "मालिक अक्सर पूछते हैं")}</h2>
          <p className="mt-5 max-w-sm text-muted-foreground">
            {t("Something else on your mind? ", "कुछ और पूछना है? ")}
            <a className="text-accent underline underline-offset-4" href={whatsappLink("Hi, I have a question about EventFlow.")}>
              {t("Ask us on WhatsApp", "WhatsApp पर पूछें")}
            </a>
          </p>
        </div>
        <Faq items={HOME_FAQ} />
      </section>

      <CtaBand />
    </>
  );
}
