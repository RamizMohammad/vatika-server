import { Link } from "@tanstack/react-router";
import { useT } from "@/lib/i18n";
import { whatsappLink } from "@/lib/site";

export const btnPrimary =
  "inline-flex items-center justify-center gap-2 rounded-full bg-primary px-6 py-3 font-semibold text-primary-foreground shadow-glow transition hover:brightness-105 active:translate-y-px";
export const btnGhost =
  "inline-flex items-center justify-center gap-2 rounded-full border border-foreground/35 bg-background/30 px-6 py-3 font-semibold backdrop-blur transition hover:border-foreground/70 hover:bg-background/50";

export function DemoButton() {
  const t = useT();
  return (
    <Link to="/contact" className={btnPrimary}>
      {t("Book a demo", "डेमो बुक करें")}
    </Link>
  );
}

export function AppButton() {
  const t = useT();
  return (
    <Link to="/download" className={btnGhost}>
      {t("Get the app", "ऐप पाएँ")}
    </Link>
  );
}

/** Closing call to action, set like a wedding invitation card: ivory, double border, marigold rule. */
export function CtaBand() {
  const t = useT();
  return (
    <section className="px-5 py-24 md:py-32">
      <div className="mx-auto max-w-4xl rounded-[2rem] bg-paper p-2 text-ink shadow-[0_40px_80px_-30px_oklch(0_0_0/60%)]">
        <div className="rounded-[1.6rem] border border-ink/15 p-1.5">
          <div className="rounded-[1.35rem] border-2 border-primary px-6 py-14 text-center md:px-16 md:py-20">
            <p className="font-display text-2xl text-sindoor">{t("You are invited", "आप आमंत्रित हैं")}</p>
            <h2 className="text-title mx-auto mt-3 max-w-2xl">{t("See your own venue running in EventFlow", "अपना वेन्यू EventFlow में चलता देखिए")}</h2>
            <p className="mx-auto mt-5 max-w-lg text-lg text-ink/75">
              {t(
                "A 30-minute call. We load your halls, your bookings and your team, then walk you through an event day.",
                "30 मिनट की कॉल। हम आपके हॉल, बुकिंग और टीम डालकर आपको इवेंट का एक दिन दिखाते हैं।",
              )}
            </p>
            <div className="mt-9 flex flex-wrap justify-center gap-3">
              <Link to="/contact" className="inline-flex items-center justify-center rounded-full bg-background px-7 py-3.5 font-semibold text-foreground transition hover:bg-leaf">
                {t("Book a demo", "डेमो बुक करें")}
              </Link>
              <a
                href={whatsappLink("Hi, I want a demo of EventFlow for my venue.")}
                className="inline-flex items-center justify-center rounded-full border border-ink/30 px-7 py-3.5 font-semibold transition hover:border-ink/70"
              >
                {t("Message us on WhatsApp", "WhatsApp पर लिखें")}
              </a>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}
