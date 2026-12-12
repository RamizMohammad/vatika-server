import { createFileRoute } from "@tanstack/react-router";
import { useT } from "@/lib/i18n";
import { pageHead } from "@/lib/seo";
import { PageHero, Section } from "@/components/site/PageHero";
import { AppButton, CtaBand } from "@/components/site/Cta";
import { FixList, StepList } from "@/components/site/StepList";
import img from "@/assets/family.jpg.asset.json";

export const Route = createFileRoute("/families")({
  head: () => pageHead("/families", "For families", "Got a booking code from your venue? Watch your celebration getting ready."),
  component: Page,
});

function Page() {
  const t = useT();
  return (
    <>
      <PageHero image={img.url} eyebrow={t("For families", "परिवारों के लिए")} title={t("Watch your celebration getting ready", "अपने समारोह की तैयारी देखिए")} sub={t("A countdown, progress for each team, approved photos and the plan for every function.", "उलटी गिनती, हर टीम की तैयारी, मंज़ूर फ़ोटो और हर रस्म का कार्यक्रम।")}>
        <AppButton />
      </PageHero>
      <Section title={t("How to start", "कैसे शुरू करें")}>
        <StepList
          steps={[
            t("Download EventFlow on your Android phone.", "अपने Android फ़ोन पर EventFlow डाउनलोड करें।"),
            t("Choose “I booked an event”.", "“मैंने इवेंट बुक किया” चुनें।"),
            t("Enter the booking code and the phone number the venue added.", "बुकिंग कोड और वेन्यू द्वारा जोड़ा गया फ़ोन नंबर डालें।"),
            t("Enter the OTP sent to that number.", "उस नंबर पर आया OTP डालें।"),
          ]}
        />
      </Section>
      <Section title={t("If something doesn't work", "अगर कुछ न चले")} className="pt-0 md:pt-0">
        <FixList
          items={[
            [t("“Number not on this booking”", "“यह नंबर बुकिंग में नहीं”"), t("Ask the venue to add your phone number to the booking.", "वेन्यू से अपना फ़ोन नंबर बुकिंग में जुड़वाएँ।")],
            [t("“Code has ended”", "“कोड खत्म”"), t("Codes stop working after the event. Ask the venue for a new one.", "इवेंट के बाद कोड बंद हो जाता है। वेन्यू से नया कोड लें।")],
          ]}
        />
      </Section>
      <CtaBand />
    </>
  );
}
