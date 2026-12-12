import { createFileRoute } from "@tanstack/react-router";
import { useT } from "@/lib/i18n";
import { pageHead } from "@/lib/seo";
import { PageHero, Section } from "@/components/site/PageHero";
import { CtaBand } from "@/components/site/Cta";
import { SITE } from "@/lib/site";
import img from "@/assets/veranda.jpg.asset.json";

export const Route = createFileRoute("/download")({
  head: () => pageHead("/download", "Download", "Get EventFlow on Android 7.0 or later."),
  component: Page,
});

function Page() {
  const t = useT();
  const live = Boolean(SITE.playStoreUrl);
  const choices: [string, string, string][] = [
    [t("Owner or staff", "मालिक या स्टाफ़"), t("“Continue as admin”", "“एडमिन के रूप में आगे बढ़ें”"), t("Sign in with the number Loopax set up for you.", "Loopax द्वारा सेट किए नंबर से लॉगिन करें।")],
    [t("Worker", "कर्मचारी"), t("“I work at a venue”", "“मैं वेन्यू में काम करता हूँ”"), t("Enter the employee code from your manager.", "मैनेजर से मिला कर्मचारी कोड डालें।")],
    [t("Family", "परिवार"), t("“I booked an event”", "“मैंने इवेंट बुक किया”"), t("Enter the booking code from your venue.", "वेन्यू से मिला बुकिंग कोड डालें।")],
  ];
  return (
    <>
      <PageHero image={img.url} eyebrow={t("Download", "डाउनलोड")} title={t("Get EventFlow", "EventFlow पाएँ")} sub={t("For Android 7.0 or later. One app for owners, staff, workers and families.", "Android 7.0 या नए फ़ोन के लिए। मालिक, स्टाफ़, कर्मचारी और परिवार, सबके लिए एक ऐप।")}>
        {live ? (
          <a href={SITE.playStoreUrl} className="inline-flex items-center rounded-full bg-primary px-6 py-3 font-semibold text-primary-foreground shadow-glow">
            {t("Get it on Google Play", "Google Play से पाएँ")}
          </a>
        ) : (
          <span className="inline-flex items-center rounded-full border border-foreground/35 bg-background/40 px-6 py-3 font-semibold backdrop-blur" aria-disabled="true">
            {t("Coming soon to Google Play", "जल्द Google Play पर")}
          </span>
        )}
      </PageHero>
      <Section title={t("Which option do I tap?", "कौन सा विकल्प दबाऊँ?")} sub={t("The app opens with three choices. Pick the one that is you.", "ऐप खुलते ही तीन विकल्प आते हैं। जो आप हैं, वही चुनें।")}>
        <div className="grid gap-x-12 md:grid-cols-3">
          {choices.map(([who, tap, how]) => (
            <div key={who} className="border-t-2 border-primary py-6">
              <h3 className="text-3xl">{who}</h3>
              <p className="mt-3 font-semibold text-accent">{tap}</p>
              <p className="mt-1 text-muted-foreground">{how}</p>
            </div>
          ))}
        </div>
      </Section>
      <section className="overflow-hidden py-20 md:py-28" aria-label={t("App screens", "ऐप स्क्रीन")}>
        <div className="mx-auto flex max-w-7xl items-center gap-5 px-5">
          <img src="/brand/eventflow-app-icon-192.png" alt="" width={64} height={64} className="rounded-2xl shadow-glow" />
          <div>
            <h2 className="font-display text-4xl">EventFlow</h2>
            <p className="text-muted-foreground">{SITE.company} · {t("Business", "बिज़नेस")} · Android 7.0+</p>
          </div>
        </div>
        <div className="mt-10 flex snap-x snap-mandatory gap-5 overflow-x-auto px-5 pb-4 [scrollbar-width:none] md:px-[max(1.25rem,calc((100vw-80rem)/2+1.25rem))]">
          {Array.from({ length: 8 }, (_, i) => (
            <img
              key={i}
              src={`/brand/play/screen-${i + 1}.png`}
              alt={t(`EventFlow screen ${i + 1}`, `EventFlow स्क्रीन ${i + 1}`)}
              loading="lazy"
              width={270}
              height={480}
              className="w-[220px] shrink-0 snap-start rounded-[1.75rem] border border-border shadow-[0_30px_60px_-30px_oklch(0_0_0/70%)] md:w-[270px]"
            />
          ))}
        </div>
      </section>
      <CtaBand />
    </>
  );
}
