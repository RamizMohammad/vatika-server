import { createFileRoute } from "@tanstack/react-router";
import { useState, type FormEvent } from "react";
import { useT } from "@/lib/i18n";
import { pageHead } from "@/lib/seo";
import { PageHero } from "@/components/site/PageHero";
import { SITE, isIndianPhone, postApi, whatsappLink } from "@/lib/site";
import img from "@/assets/veranda.jpg.asset.json";

export const Route = createFileRoute("/contact")({
  head: () => pageHead("/contact", "Book a demo", "Book a demo of EventFlow for your wedding or banquet venue."),
  component: Contact,
});

const field = "w-full rounded-xl border border-ink/20 bg-white/70 px-4 py-3 text-ink placeholder:text-ink/40 focus:border-ink/60 focus:outline-none";
const label = "grid gap-1.5 font-semibold text-ink/80";

function Contact() {
  const t = useT();
  const [state, setState] = useState<"idle" | "sending" | "ok" | "error">("idle");
  const [phoneErr, setPhoneErr] = useState(false);
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (state === "sending") return;
    const data = Object.fromEntries(new FormData(e.currentTarget)) as Record<string, string>;
    if (data["website"]) return; // honeypot
    if (!isIndianPhone(data["phone"] ?? "")) {
      setPhoneErr(true);
      return;
    }
    setPhoneErr(false);
    setState("sending");
    try {
      // Lands with the Loopax team (email + the console's audit log).
      await postApi("/public/demo-requests", {
        name: data["name"],
        phone: data["phone"],
        venue: data["venue"],
        city: data["city"],
        email: data["email"] || null,
        venue_type: data["venueType"] || null,
        events_per_month: data["eventsPerMonth"] || null,
        call_time: data["callTime"] || null,
        message: data["message"] || null,
        website: data["website"] || null,
      });
      setState("ok");
    } catch {
      setState("error");
    }
  }
  const opt = (value: string, en: string, hi: string) => (
    <option key={value} value={value}>
      {t(en, hi)}
    </option>
  );
  return (
    <>
      <PageHero image={img.url} eyebrow={t("Contact", "संपर्क")} title={t("Book a demo", "डेमो बुक करें")} sub={t("Tell us about your venue and we will call you at a time that suits you.", "अपने वेन्यू के बारे में बताइए, हम आपके समय पर कॉल करेंगे।")} />
      <section className="mx-auto grid max-w-7xl gap-12 px-5 py-20 md:py-28 lg:grid-cols-[1fr_340px] lg:gap-16">
        <div className="rounded-[2rem] bg-paper p-2 text-ink shadow-[0_40px_80px_-30px_oklch(0_0_0/60%)]">
          <div className="rounded-[1.6rem] border border-ink/15 p-6 md:p-10">
            {state === "ok" ? (
              <div role="status" className="py-16 text-center">
                <p className="font-display text-5xl">{t("Thank you", "धन्यवाद")}</p>
                <p className="mt-3 text-lg text-ink/75">{t("We will call you at the time you picked.", "आपके चुने समय पर हम कॉल करेंगे।")}</p>
              </div>
            ) : (
              <form onSubmit={submit} className="grid gap-5 md:grid-cols-2">
                <h2 className="font-display text-4xl md:col-span-2">{t("Your details", "आपकी जानकारी")}</h2>
                <input name="website" tabIndex={-1} autoComplete="off" className="hidden" aria-hidden />
                <label className={label}>
                  {t("Your name", "आपका नाम")}
                  <input required name="name" autoComplete="name" className={field} />
                </label>
                <label className={label}>
                  {t("Venue name", "वेन्यू का नाम")}
                  <input required name="venue" className={field} />
                </label>
                <label className={label}>
                  {t("City", "शहर")}
                  <input required name="city" autoComplete="address-level2" className={field} />
                </label>
                <label className={label}>
                  {t("Mobile number", "मोबाइल नंबर")}
                  <input required name="phone" inputMode="tel" autoComplete="tel" placeholder="98765 43210" className={field} aria-invalid={phoneErr} aria-describedby={phoneErr ? "phone-err" : undefined} />
                  {phoneErr && (
                    <span id="phone-err" className="font-normal text-sindoor">
                      {t("Enter a 10-digit Indian mobile number, like 98765 43210.", "10 अंकों का भारतीय मोबाइल नंबर डालें, जैसे 98765 43210।")}
                    </span>
                  )}
                </label>
                <label className={label}>
                  {t("Email (optional)", "ईमेल (वैकल्पिक)")}
                  <input type="email" name="email" autoComplete="email" className={field} />
                </label>
                <label className={label}>
                  {t("Type of venue", "वेन्यू का प्रकार")}
                  <select name="venueType" className={field}>
                    {opt("Banquet hall", "Banquet hall", "बैंक्वेट हॉल")}
                    {opt("Lawn / marriage garden", "Lawn or marriage garden", "लॉन या मैरिज गार्डन")}
                    {opt("Resort", "Resort", "रिसॉर्ट")}
                    {opt("Other", "Other", "अन्य")}
                  </select>
                </label>
                <label className={label}>
                  {t("Events per month", "हर महीने इवेंट")}
                  <select name="eventsPerMonth" className={field}>
                    {["1–5", "6–15", "16–30", "30+"].map((v) => opt(v, v, v))}
                  </select>
                </label>
                <label className={label}>
                  {t("Best time to call", "कॉल का सही समय")}
                  <select name="callTime" className={field}>
                    {opt("Morning", "Morning", "सुबह")}
                    {opt("Afternoon", "Afternoon", "दोपहर")}
                    {opt("Evening", "Evening", "शाम")}
                  </select>
                </label>
                <label className={`${label} md:col-span-2`}>
                  {t("Anything we should know (optional)", "कुछ और बताना हो (वैकल्पिक)")}
                  <textarea name="message" rows={4} className={field} />
                </label>
                {state === "error" && (
                  <p role="alert" className="text-sindoor md:col-span-2">
                    {t("Your request didn't go through. Try again, or message us on WhatsApp.", "अनुरोध नहीं गया। फिर कोशिश करें, या WhatsApp पर लिखें।")}
                  </p>
                )}
                <button disabled={state === "sending"} className="rounded-full bg-background px-7 py-3.5 font-semibold text-foreground transition hover:bg-leaf disabled:opacity-60 md:col-span-2 md:justify-self-start">
                  {state === "sending" ? t("Booking your demo…", "डेमो बुक हो रहा है…") : t("Book a demo", "डेमो बुक करें")}
                </button>
              </form>
            )}
          </div>
        </div>
        <aside className="space-y-8 lg:pt-6">
          <div>
            <h2 className="font-display text-3xl">{t("Rather talk now?", "अभी बात करनी है?")}</h2>
            <a href={whatsappLink("Hi, I want a demo of EventFlow for my venue.")} className="mt-4 inline-flex w-full items-center justify-center rounded-full bg-primary px-5 py-3 font-semibold text-primary-foreground shadow-glow">
              {t("Message us on WhatsApp", "WhatsApp पर लिखें")}
            </a>
          </div>
          <dl className="divide-y divide-border border-y border-border">
            <div className="py-4">
              <dt className="text-muted-foreground">{t("Phone", "फ़ोन")}</dt>
              <dd className="text-lg">
                <a href={`tel:${SITE.phoneTel}`}>{SITE.phoneDisplay}</a>
              </dd>
            </div>
            <div className="py-4">
              <dt className="text-muted-foreground">{t("Email", "ईमेल")}</dt>
              <dd className="text-lg">
                <a className="text-accent" href={`mailto:${SITE.supportEmail}`}>
                  {SITE.supportEmail}
                </a>
              </dd>
            </div>
          </dl>
          <p className="text-muted-foreground">{SITE.company}</p>
        </aside>
      </section>
    </>
  );
}
