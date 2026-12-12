import { createFileRoute } from "@tanstack/react-router";
import { useT } from "@/lib/i18n";
import { pageHead } from "@/lib/seo";
import { PageHero, Section } from "@/components/site/PageHero";
import { AppButton, CtaBand } from "@/components/site/Cta";
import { FixList, StepList } from "@/components/site/StepList";
import img from "@/assets/team-prep.jpg.asset.json";

export const Route = createFileRoute("/workers")({
  head: () => pageHead("/workers", "For workers", "Got an employee code? See today’s work, mark it done, add a photo."),
  component: Page,
});

function Page() {
  const t = useT();
  return (
    <>
      <PageHero image={img.url} eyebrow={t("For workers", "कर्मचारियों के लिए")} title={t("Your work for today, simply", "आज का काम, आसानी से")} sub={t("Start, Done, add a photo, or tap “I am stuck”.", "शुरू, हो गया, फ़ोटो डालें, या “मैं अटका हूँ” दबाएँ।")}>
        <AppButton />
      </PageHero>
      <Section title={t("How to start", "कैसे शुरू करें")}>
        <StepList
          steps={[
            t("Download EventFlow on your Android phone.", "अपने Android फ़ोन पर EventFlow डाउनलोड करें।"),
            t("Choose “I work at a venue”.", "“मैं वेन्यू में काम करता हूँ” चुनें।"),
            t("Enter your employee code and phone number, then the OTP.", "कर्मचारी कोड और फ़ोन नंबर डालें, फिर OTP।"),
            t("Full-time staff take a photo once, so the manager knows it is you.", "स्थायी स्टाफ़ एक बार फ़ोटो लेते हैं, ताकि मैनेजर पहचान सके।"),
            t("Set a 4-digit PIN. You use it every day after that.", "4 अंकों का PIN बनाएँ। इसके बाद रोज़ यही चलेगा।"),
          ]}
        />
      </Section>
      <Section title={t("If something doesn't work", "अगर कुछ न चले")} className="pt-0 md:pt-0">
        <FixList
          items={[
            [t("Forgot your PIN", "PIN भूल गए"), t("Ask your manager to reset it from their phone.", "मैनेजर से अपने फ़ोन से रीसेट करवाएँ।")],
            [t("New phone", "नया फ़ोन"), t("Your manager moves your account to the new phone.", "मैनेजर आपका अकाउंट नए फ़ोन पर डाल देगा।")],
            [t("“Code has ended”", "“कोड खत्म”"), t("One-time codes stop after the event. Ask your manager for a new one.", "एक दिन वाले कोड इवेंट के बाद बंद हो जाते हैं। मैनेजर से नया लें।")],
          ]}
        />
      </Section>
      <CtaBand />
    </>
  );
}
