import { createFileRoute } from "@tanstack/react-router";
import { useT } from "@/lib/i18n";
import { pageHead } from "@/lib/seo";
import { PageHero } from "@/components/site/PageHero";
import { CtaBand, DemoButton } from "@/components/site/Cta";
import { PhoneDemo } from "@/components/site/PhoneDemo";
import img from "@/assets/team-prep.jpg.asset.json";

export const Route = createFileRoute("/features")({
  head: () => pageHead("/features", "Features", "Bookings, bills, Hisaab, task board, worker and family apps in one Android app."),
  component: Page,
});

type Group = { id: string; en: string; hi: string; items: [string, string][] };

const GROUPS: Group[] = [
  {
    id: "bookings",
    en: "Bookings",
    hi: "बुकिंग",
    items: [
      ["Several functions in one booking: Mehendi, Haldi, Wedding, Reception", "एक बुकिंग में कई रस्में: मेहंदी, हल्दी, शादी, रिसेप्शन"],
      ["Clash check before you confirm, with set-up time between events", "पक्का करने से पहले टकराव की जाँच, दो इवेंट के बीच सेटअप समय के साथ"],
      ["Rooms by the night, and tentative holds that lapse on their own", "कमरे रात के हिसाब से, और कच्ची बुकिंग जो अपने-आप खत्म हो जाती है"],
      ["Calendar, day view and an enquiries inbox that turns into bookings", "कैलेंडर, दिन का व्यू और पूछताछ जो सीधे बुकिंग बनती है"],
    ],
  },
  {
    id: "money",
    en: "Money and Hisaab",
    hi: "पैसा और हिसाब",
    items: [
      ["GST on or off, discounts, and cash, UPI, bank or cheque with receipt numbers", "GST चालू या बंद, छूट, और नकद, UPI, बैंक या चेक, रसीद नंबर के साथ"],
      ["Invoice, receipt and confirmation letter as a PDF on WhatsApp", "बिल, रसीद और कन्फ़र्मेशन लेटर PDF में WhatsApp पर"],
      ["Hisaab: day book, cash in hand, dues, vendors and staff pay", "हिसाब: रोज़नामचा, हाथ में नकद, बकाया, वेंडर और स्टाफ़ वेतन"],
      ["Eight ready reports in Excel or PDF, plus a DG set and diesel log", "आठ तैयार रिपोर्ट Excel या PDF में, साथ में DG और डीज़ल लॉग"],
    ],
  },
  {
    id: "events",
    en: "The event day",
    hi: "इवेंट का दिन",
    items: [
      ["Readiness at a glance, and the schedule: Baraat, Varmala, Dinner, Pheras", "एक नज़र में तैयारी, और कार्यक्रम: बारात, वरमाला, खाना, फेरे"],
      ["A task board with times, order, photo proof and reasons when someone is stuck", "काम का बोर्ड: समय, क्रम, फ़ोटो सबूत और अटकने की वजह"],
      ["Ready task lists for a wedding, reception, Mehendi, Haldi and birthday", "शादी, रिसेप्शन, मेहंदी, हल्दी और जन्मदिन के लिए तैयार काम की सूची"],
      ["An updates bell for payments, enquiries, stuck tasks and holds about to end", "पेमेंट, पूछताछ, अटके काम और खत्म होती बुकिंग की घंटी"],
    ],
  },
  {
    id: "control",
    en: "People and control",
    hi: "लोग और नियंत्रण",
    items: [
      ["Invite a manager and an accountant, with switches for money and settings", "मैनेजर और अकाउंटेंट जोड़ें, पैसे और सेटिंग के स्विच के साथ"],
      ["Full-time and one-time workers, each with their own code", "स्थायी और एक दिन के कर्मचारी, हर एक का अपना कोड"],
      ["Fingerprint app lock, and a record of every important action", "फ़िंगरप्रिंट लॉक, और हर ज़रूरी काम का रिकॉर्ड"],
    ],
  },
  {
    id: "worker",
    en: "Worker app",
    hi: "वर्कर ऐप",
    items: [
      ["Big screens: today's work, Start, Done, add a photo, I am stuck", "बड़ी स्क्रीन: आज का काम, शुरू, हो गया, फ़ोटो डालें, मैं अटका हूँ"],
      ["Hindi or English, made for people who read little", "हिंदी या अंग्रेज़ी, कम पढ़े-लिखे लोगों के लिए भी"],
    ],
  },
  {
    id: "family",
    en: "Family app",
    hi: "परिवार ऐप",
    items: [
      ["Countdown, progress for each team and photos the venue has approved", "उलटी गिनती, हर टीम की तैयारी और वेन्यू की मंज़ूर फ़ोटो"],
      ["Their payments if you share them, the plan for each day and updates — never staff names or internal notes", "अगर आप दिखाएँ तो उनकी पेमेंट, हर दिन का कार्यक्रम और अपडेट — स्टाफ़ के नाम या अंदर की बातें कभी नहीं"],
    ],
  },
];

function Page() {
  const t = useT();
  return (
    <>
      <PageHero image={img.url} eyebrow={t("Features", "सुविधाएँ")} title={t("Everything your venue runs on", "आपके वेन्यू की हर ज़रूरत")} sub={t("Bookings, money, the event day, your team, your workers and the families.", "बुकिंग, पैसा, इवेंट का दिन, आपकी टीम, कर्मचारी और परिवार।")}>
        <DemoButton />
      </PageHero>

      <section className="mx-auto max-w-7xl px-5 py-24 md:py-32">
        <PhoneDemo />
      </section>

      <section className="mx-auto max-w-7xl px-5 pb-12">
        {GROUPS.map((g) => (
          <div key={g.id} id={g.id} className="grid scroll-mt-28 gap-6 border-t border-border py-12 lg:grid-cols-[360px_1fr] lg:gap-16 lg:py-16">
            <h2 className="text-[clamp(2rem,3.4vw,2.9rem)] leading-tight lg:sticky lg:top-28 lg:self-start">{t(g.en, g.hi)}</h2>
            <ul className="divide-y divide-border">
              {g.items.map(([en, hi]) => (
                <li key={en} className="flex gap-4 py-5 text-lg first:pt-1">
                  <span className="mt-[0.7em] size-2 shrink-0 rounded-full bg-primary" aria-hidden />
                  {t(en, hi)}
                </li>
              ))}
            </ul>
          </div>
        ))}
      </section>
      <CtaBand />
    </>
  );
}
