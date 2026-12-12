import { Link } from "@tanstack/react-router";
import { SITE, whatsappLink } from "@/lib/site";
import { useT } from "@/lib/i18n";

export function Footer() {
  const t = useT();
  const linkCls = "text-muted-foreground transition hover:text-foreground";
  const head = "mb-2 font-semibold text-foreground";
  return (
    <footer className="border-t border-border bg-muted">
      <div className="mx-auto grid max-w-7xl gap-12 px-5 py-16 md:grid-cols-[1.6fr_1fr_1fr_1fr]">
        <div>
          <div className="flex items-center gap-2.5">
            <img src="/favicon.svg" alt="" width={34} height={34} className="rounded-lg" />
            <span className="font-display text-3xl leading-none">EventFlow</span>
          </div>
          <p className="mt-4 max-w-xs text-muted-foreground">
            {t("Bookings, Hisaab, the team and the family's view of their celebration, in one Android app.", "बुकिंग, हिसाब, टीम और परिवार के लिए समारोह की झलक, एक Android ऐप में।")}
          </p>
          <div className="mt-5 flex flex-col gap-1">
            <a href={`mailto:${SITE.supportEmail}`} className="text-accent hover:underline">
              {SITE.supportEmail}
            </a>
            <a href={whatsappLink("Hi, I have a question about EventFlow.")} className="text-accent hover:underline">
              {t("WhatsApp us", "WhatsApp करें")}
            </a>
          </div>
        </div>
        <div className="flex flex-col gap-2">
          <p className={head}>{t("Product", "प्रोडक्ट")}</p>
          <Link to="/features" className={linkCls}>{t("Features", "सुविधाएँ")}</Link>
          <Link to="/pricing" className={linkCls}>{t("Pricing", "कीमत")}</Link>
          <Link to="/download" className={linkCls}>{t("Download", "डाउनलोड")}</Link>
          <Link to="/security" className={linkCls}>{t("Security", "सुरक्षा")}</Link>
          <a href={SITE.showcase.url} target="_blank" rel="noreferrer" className={linkCls}>
            {t("Live at", "लाइव:")} {SITE.showcase.name} ↗
          </a>
        </div>
        <div className="flex flex-col gap-2">
          <p className={head}>{t("Help", "मदद")}</p>
          <Link to="/families" className={linkCls}>{t("For families", "परिवारों के लिए")}</Link>
          <Link to="/workers" className={linkCls}>{t("For workers", "कर्मचारियों के लिए")}</Link>
          <Link to="/contact" className={linkCls}>{t("Contact", "संपर्क")}</Link>
          <Link to="/support" className={linkCls}>{t("Help and support", "मदद और सहायता")}</Link>
          <Link to="/brand" className={linkCls}>{t("Brand and press kit", "ब्रांड और प्रेस किट")}</Link>
        </div>
        <div className="flex flex-col gap-2">
          <p className={head}>{t("Legal", "कानूनी")}</p>
          <Link to="/privacy" className={linkCls}>{t("Privacy policy", "प्राइवेसी पॉलिसी")}</Link>
          <Link to="/terms" className={linkCls}>{t("Terms of use", "उपयोग की शर्तें")}</Link>
          <Link to="/delete-account" className={linkCls}>{t("Delete my account", "मेरा अकाउंट हटाएँ")}</Link>
        </div>
      </div>
      <div className="border-t border-border">
        <div className="mx-auto flex max-w-7xl flex-wrap justify-between gap-2 px-5 py-6 text-sm text-muted-foreground">
          <p>© {new Date().getFullYear()} {SITE.company}. {t("All rights reserved.", "सर्वाधिकार सुरक्षित।")}</p>
          <p>
            {t("Made in India for Indian venues.", "भारतीय वेन्यू के लिए, भारत में बना।")}{" "}
            <a href="https://www.mohammadramiz.in/" target="_blank" rel="noreferrer" className="underline-offset-4 hover:underline">
              {t("Built by Mohammad Ramiz", "मोहम्मद रमीज़ द्वारा")}
            </a>
          </p>
        </div>
      </div>
    </footer>
  );
}
