import { createFileRoute } from "@tanstack/react-router";
import { Ban, Building2, Camera, Link2Off, Lock } from "lucide-react";
import { useT } from "@/lib/i18n";
import { pageHead } from "@/lib/seo";
import { PageHero, Section } from "@/components/site/PageHero";
import { CtaBand, DemoButton } from "@/components/site/Cta";
import { SITE } from "@/lib/site";
import img from "@/assets/venue-aerial.jpg.asset.json";

export const Route = createFileRoute("/security")({
  head: () => pageHead("/security", "Security and privacy", "How EventFlow keeps each venue’s data separate and private."),
  component: Page,
});

function Page() {
  const t = useT();
  const points = [
    { icon: Building2, en: ["Each venue stands alone", "Your venue's data is kept fully separate from every other venue."], hi: ["हर वेन्यू अलग", "आपके वेन्यू का डेटा बाकी हर वेन्यू से पूरी तरह अलग रहता है।"] },
    { icon: Lock, en: ["Locked sign-in", "Everything travels over HTTPS. Sign-in is by OTP, with an optional password and fingerprint lock."], hi: ["सुरक्षित लॉगिन", "सब कुछ HTTPS पर जाता है। लॉगिन OTP से, साथ में पासवर्ड और फ़िंगरप्रिंट लॉक।"] },
    { icon: Camera, en: ["Worker photos, with consent", "Taken only with permission, stored privately, with location removed."], hi: ["कर्मचारी फ़ोटो, सहमति से", "सिर्फ़ अनुमति से, निजी रूप से रखी जाती हैं, लोकेशन हटाकर।"] },
    { icon: Link2Off, en: ["Links that expire", "Shared PDF links stop working after a while. Nothing is sold or used for ads."], hi: ["लिंक जो खत्म होते हैं", "शेयर किए PDF लिंक कुछ समय बाद बंद हो जाते हैं। कुछ भी बेचा या विज्ञापन में इस्तेमाल नहीं होता।"] },
    { icon: Ban, en: ["No tampered phones", "The app does not open on rooted or tampered phones."], hi: ["छेड़े गए फ़ोन नहीं", "रूटेड या छेड़े गए फ़ोन पर ऐप नहीं खुलता।"] },
  ] as const;
  return (
    <>
      <PageHero image={img.url} eyebrow={t("Security", "सुरक्षा")} title={t("Your data stays yours", "आपका डेटा आपका ही रहता है")} sub={t("Plain answers on how we protect your venue.", "हम आपके वेन्यू को कैसे सुरक्षित रखते हैं, साफ़ शब्दों में।")}>
        <DemoButton />
      </PageHero>
      <Section title={t("What we do", "हम क्या करते हैं")}>
        <ul className="grid gap-x-16 md:grid-cols-2">
          {points.map((p) => {
            const [h, d] = t("en", "hi") === "en" ? p.en : p.hi;
            return (
              <li key={p.en[0]} className="flex gap-5 border-t border-border py-8">
                <span className="grid size-12 shrink-0 place-items-center rounded-full bg-leaf text-primary">
                  <p.icon size={22} aria-hidden />
                </span>
                <div>
                  <h3 className="text-2xl">{h}</h3>
                  <p className="mt-1 text-muted-foreground">{d}</p>
                </div>
              </li>
            );
          })}
        </ul>
        <p className="mt-10 text-lg">
          {t("Want your data removed? ", "अपना डेटा हटवाना है? ")}
          <a className="text-accent underline underline-offset-4" href={SITE.legal.deleteAccount}>
            {t("Ask for data deletion", "डेटा हटाने का अनुरोध करें")}
          </a>
        </p>
      </Section>
      <CtaBand />
    </>
  );
}
