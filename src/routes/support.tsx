import { createFileRoute, Link } from "@tanstack/react-router";
import { Mail, MessageCircle, ShieldCheck, Trash2 } from "lucide-react";
import { useT } from "@/lib/i18n";
import { pageHead } from "@/lib/seo";
import { LegalPage } from "@/components/site/LegalPage";
import { SITE, whatsappLink } from "@/lib/site";

export const Route = createFileRoute("/support")({
  head: () => pageHead("/support", "Help and support", "Answers for venue owners, staff, workers and families using EventFlow, and how to reach us."),
  component: Page,
});

function Page() {
  const t = useT();
  const faq: [string, string, string, string][] = [
    ["I can't sign in. What do I do?", "Owners and staff sign in with the mobile number or email the venue (or Loopax) set up, and a one-time code. Workers use the employee code from their manager; families use the booking code from the venue. If the code has ended, ask the venue for a new one.", "लॉगिन नहीं हो रहा?", "मालिक और स्टाफ़ अपने नंबर/ईमेल और OTP से, कर्मचारी मैनेजर के कोड से, और परिवार वेन्यू के बुकिंग कोड से लॉगिन करते हैं।"],
    ["I didn't get the one-time code.", "Wait 30 seconds and tap Resend. Check the number. You can ask for a few codes an hour; after that, wait a little and try again.", "OTP नहीं आया?", "30 सेकंड रुककर फिर से भेजें दबाएँ। नंबर जाँचें।"],
    ["I lost my phone.", "Tell your venue owner at once. They can sign your phone out from the app. Then sign in again on your new phone.", "फ़ोन खो गया?", "तुरंत वेन्यू मालिक को बताइए, वे आपका फ़ोन ऐप से साइन आउट कर सकते हैं।"],
    ["The app says my phone is not safe.", "EventFlow does not open on rooted or tampered phones, to protect the venue's data. Use a normal phone.", "ऐप कहता है फ़ोन सुरक्षित नहीं?", "रूटेड या छेड़े गए फ़ोन पर ऐप नहीं खुलता।"],
    ["How do families see their celebration?", "The venue gives each booking a code. In the app, tap “I booked an event” and enter it to follow the schedule, progress, photos and payments.", "परिवार अपना समारोह कैसे देखें?", "ऐप में “मैंने इवेंट बुक किया” दबाकर वेन्यू का बुकिंग कोड डालें।"],
  ];
  return (
    <LegalPage title={t("Help and support", "मदद और सहायता")} hindi={t("Quick answers, and how to reach the EventFlow team.", "जल्दी जवाब, और EventFlow टीम से संपर्क।")} updated={false}>
      <section>
        <div className="grid gap-4 sm:grid-cols-2">
          <a href={`mailto:${SITE.supportEmail}`} className="flex items-center gap-4 rounded-2xl border border-border bg-muted/50 p-5 !no-underline transition hover:border-primary">
            <Mail className="size-6 text-accent" />
            <span><span className="block font-semibold text-foreground">{t("Email us", "ईमेल करें")}</span><span className="text-sm text-muted-foreground">{SITE.supportEmail}</span></span>
          </a>
          <a href={whatsappLink("Hi, I need help with the EventFlow app.")} className="flex items-center gap-4 rounded-2xl border border-border bg-muted/50 p-5 !no-underline transition hover:border-primary">
            <MessageCircle className="size-6 text-accent" />
            <span><span className="block font-semibold text-foreground">WhatsApp</span><span className="text-sm text-muted-foreground">{t("Usually within a working day", "आमतौर पर एक कामकाजी दिन में")}</span></span>
          </a>
          <Link to="/security" className="flex items-center gap-4 rounded-2xl border border-border bg-muted/50 p-5 !no-underline transition hover:border-primary">
            <ShieldCheck className="size-6 text-accent" />
            <span><span className="block font-semibold text-foreground">{t("Security and privacy", "सुरक्षा और प्राइवेसी")}</span><span className="text-sm text-muted-foreground">{t("How your data is kept safe", "आपका डेटा कैसे सुरक्षित है")}</span></span>
          </Link>
          <Link to="/delete-account" className="flex items-center gap-4 rounded-2xl border border-border bg-muted/50 p-5 !no-underline transition hover:border-primary">
            <Trash2 className="size-6 text-accent" />
            <span><span className="block font-semibold text-foreground">{t("Delete my account", "मेरा अकाउंट हटाएँ")}</span><span className="text-sm text-muted-foreground">{t("And what happens to your data", "और आपके डेटा का क्या होता है")}</span></span>
          </Link>
        </div>
      </section>
      <section>
        <h2>{t("Common questions", "आम सवाल")}</h2>
        <div className="mt-4 divide-y divide-border border-y border-border">
          {faq.map(([q, a, qh, ah]) => (
            <details key={q} className="group py-4">
              <summary className="flex cursor-pointer list-none items-center justify-between gap-4 text-lg font-semibold text-foreground">
                {t(q, qh)}
                <span className="text-accent transition group-open:rotate-45">+</span>
              </summary>
              <p className="text-muted-foreground">{t(a, ah)}</p>
            </details>
          ))}
        </div>
      </section>
      <section>
        <h2>{t("About the app", "ऐप के बारे में")}</h2>
        <p>
          {SITE.name} {t("is made by", "बनाया है")} {SITE.company}, {SITE.address}. {t("Android package", "Android पैकेज")}: <code>{SITE.packageName}</code>.
        </p>
      </section>
    </LegalPage>
  );
}
