import { createFileRoute } from "@tanstack/react-router";
import { useT } from "@/lib/i18n";
import { pageHead } from "@/lib/seo";
import { PageHero, Section } from "@/components/site/PageHero";
import { CtaBand, DemoButton } from "@/components/site/Cta";
import img from "@/assets/veranda.jpg.asset.json";

export const Route = createFileRoute("/pricing")({
  head: () => pageHead("/pricing", "Pricing", "EventFlow plans for wedding and banquet venues. Setup and training by Loopax."),
  component: Page,
});

function Page() {
  const t = useT();
  const plans = [1, 2, 3];
  const answers: [string, string, string, string][] = [
    ["Is there a trial?", "क्या ट्रायल है?", "[Placeholder]", "[प्लेसहोल्डर]"],
    ["How do I pay?", "पेमेंट कैसे करें?", "[Placeholder]", "[प्लेसहोल्डर]"],
    ["Can I stop any time?", "क्या कभी भी बंद कर सकते हैं?", "Yes. Cancel whenever you like and download your reports first.", "हाँ। जब चाहें बंद करें, पहले अपनी रिपोर्ट डाउनलोड कर लें।"],
    ["Do I get a GST invoice?", "क्या GST बिल मिलेगा?", "Yes, every time.", "हाँ, हर बार।"],
  ];
  return (
    <>
      <PageHero image={img.url} eyebrow={t("Pricing", "कीमत")} title={t("Simple plans, set up for you", "आसान प्लान, सेटअप हमारी ओर से")} sub={t("Every plan includes setup and training by Loopax.", "हर प्लान में Loopax का सेटअप और ट्रेनिंग शामिल है।")} />
      <section className="mx-auto max-w-7xl px-5 py-24 md:py-32">
        <div className="grid border-y border-border md:grid-cols-3 md:divide-x md:divide-border">
          {plans.map((n) => (
            <div key={n} className={`flex flex-col px-0 py-10 md:px-10 ${n === 2 ? "md:bg-muted" : ""}`}>
              <h2 className="font-display text-3xl">[{t(`Plan ${n} name`, `प्लान ${n} का नाम`)}]</h2>
              <p className="mt-6 font-display text-6xl leading-none">
                ₹[—] <span className="font-sans text-lg text-muted-foreground">/ {t("month", "महीना")}</span>
              </p>
              <p className="mt-2 text-muted-foreground">₹[—] / {t("year", "साल")}</p>
              <ul className="mt-8 flex-1 divide-y divide-border border-t border-border">
                {[t("[Venues]", "[वेन्यू]"), t("[Admin users]", "[एडमिन]"), t("[Workers]", "[कर्मचारी]"), t("[Storage]", "[स्टोरेज]")].map((x) => (
                  <li key={x} className="py-3">{x}</li>
                ))}
              </ul>
              <div className="mt-8">
                <DemoButton />
              </div>
            </div>
          ))}
        </div>
      </section>
      <Section title={t("Pricing questions", "कीमत से जुड़े सवाल")} className="pt-0 md:pt-0">
        <dl className="grid gap-x-16 md:grid-cols-2">
          {answers.map(([qe, qh, ae, ah]) => (
            <div key={qe} className="border-t border-border py-6">
              <dt className="text-lg font-semibold">{t(qe, qh)}</dt>
              <dd className="mt-1 text-muted-foreground">{t(ae, ah)}</dd>
            </div>
          ))}
        </dl>
      </Section>
      <CtaBand />
    </>
  );
}
