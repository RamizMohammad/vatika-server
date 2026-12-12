import { Accordion, AccordionContent, AccordionItem, AccordionTrigger } from "@/components/ui/accordion";
import { useT } from "@/lib/i18n";

export type QA = { q: [string, string]; a: [string, string] };

export const MAIN_FAQ: QA[] = [
  { q: ["Does it work in Hindi?", "क्या यह हिंदी में चलता है?"], a: ["Yes. Every screen works in English and Hindi, and each person can pick their own language.", "हाँ। हर स्क्रीन अंग्रेज़ी और हिंदी में है, और हर व्यक्ति अपनी भाषा चुन सकता है।"] },
  { q: ["Do my workers need a smartphone?", "क्या कर्मचारियों को स्मार्टफ़ोन चाहिए?"], a: ["Workers who get tasks need any Android phone. The worker screens are big and simple, made for people who read little.", "जिन्हें काम मिलता है उन्हें कोई भी Android फ़ोन चाहिए। वर्कर स्क्रीन बड़ी और आसान हैं, कम पढ़े-लिखे लोगों के लिए भी।"] },
  { q: ["Can I use it for more than one venue?", "क्या एक से ज़्यादा वेन्यू के लिए चला सकते हैं?"], a: ["Yes. Each venue is kept fully separate. Tell us how many you run and we set them up.", "हाँ। हर वेन्यू पूरी तरह अलग रहता है। बताइए कितने हैं, हम सेटअप कर देंगे।"] },
  { q: ["Is my data safe?", "क्या मेरा डेटा सुरक्षित है?"], a: ["Your venue's data is kept apart from every other venue, sent only over HTTPS, and never sold or used for ads.", "आपके वेन्यू का डेटा बाकी सबसे अलग रहता है, सिर्फ़ HTTPS से जाता है, और कभी बेचा या विज्ञापन में इस्तेमाल नहीं होता।"] },
  { q: ["Can families see our money or staff?", "क्या परिवार हमारा पैसा या स्टाफ़ देख सकते हैं?"], a: ["No. Families only see what you choose to share: progress, approved photos, the plan and, if you allow, their own payments.", "नहीं। परिवार सिर्फ़ वही देखते हैं जो आप दिखाना चाहें: तैयारी, मंज़ूर फ़ोटो, कार्यक्रम और, अगर आप चाहें, उनकी अपनी पेमेंट।"] },
  { q: ["What if the internet is slow?", "अगर इंटरनेट धीमा हो तो?"], a: ["The app is built to stay light and work on slow mobile data.", "ऐप हल्का है और धीमे मोबाइल डेटा पर भी चलता है।"] },
  { q: ["How long does setup take?", "सेटअप में कितना समय लगता है?"], a: ["Loopax sets up your venue and trains your team. [Placeholder: typical setup time]", "Loopax आपका वेन्यू सेट करता है और टीम को सिखाता है। [प्लेसहोल्डर: सेटअप का समय]"] },
  { q: ["Is there an iPhone app?", "क्या iPhone ऐप है?"], a: ["EventFlow is Android first. An iPhone version is coming later.", "EventFlow पहले Android पर है। iPhone वर्ज़न बाद में आएगा।"] },
  { q: ["Can I export my data?", "क्या मैं अपना डेटा निकाल सकता हूँ?"], a: ["Yes. Reports download as Excel or PDF any time.", "हाँ। रिपोर्ट कभी भी Excel या PDF में डाउनलोड होती हैं।"] },
];

export function Faq({ items }: { items: QA[] }) {
  const t = useT();
  return (
    <Accordion type="single" collapsible className="border-t border-border">
      {items.map((it, i) => (
        <AccordionItem key={i} value={`q${i}`} className="border-b border-border">
          <AccordionTrigger className="py-5 text-left text-lg font-semibold hover:no-underline [&[data-state=open]]:text-accent">{t(it.q[0], it.q[1])}</AccordionTrigger>
          <AccordionContent className="pb-6 text-base leading-relaxed text-muted-foreground">{t(it.a[0], it.a[1])}</AccordionContent>
        </AccordionItem>
      ))}
    </Accordion>
  );
}

export function faqJsonLd(items: QA[]) {
  return JSON.stringify({
    "@context": "https://schema.org",
    "@type": "FAQPage",
    mainEntity: items.map((i) => ({ "@type": "Question", name: i.q[0], acceptedAnswer: { "@type": "Answer", text: i.a[0] } })),
  });
}
