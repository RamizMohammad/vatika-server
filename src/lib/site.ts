// All site-wide settings live here. Replace placeholders when real values arrive.
export const SITE = {
  name: "EventFlow",
  company: "Loopax Technologies",
  url: "https://eventflow.mohammadramiz.in",
  supportEmail: "support@loopax.online",
  address: "Gaya Road, Islampur, Nalanda, Bihar, India",
  phoneDisplay: "+91 00000 00000", // placeholder: Loopax support number
  phoneTel: "+910000000000", // placeholder
  whatsappNumber: "910000000000", // placeholder, digits only
  playStoreUrl: "", // set when the app is live: https://play.google.com/store/apps/details?id=in.loopax.ramiz.eventflow
  packageName: "in.loopax.ramiz.eventflow",
  // The EventFlow API. The website's forms post here; this site must be in the API's CORS_ORIGINS.
  api: "https://api.eventflow.loopax.online/api/v1",
  /** Legal pages live on this site (Play Console URLs). The API keeps plain copies at /legal/*. */
  legal: {
    privacy: "/privacy",
    terms: "/terms",
    deleteAccount: "/delete-account",
    support: "/support",
  },
  legalEffective: "11 December 2026",
  /** A venue running on EventFlow (shown as a live example). */
  showcase: { name: "Vrindavan Vatika", url: "https://vrindavanvatika.co.in" },
} as const;

/** POST JSON to the EventFlow API. Returns the parsed body, or throws with the API's message. */
export async function postApi<T = { ok: boolean; message?: string }>(path: string, body: unknown): Promise<T> {
  const r = await fetch(`${SITE.api}${path}`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Accept: "application/json" },
    body: JSON.stringify(body),
  });
  const data = (await r.json().catch(() => ({}))) as T & { error?: { message?: string } };
  if (!r.ok) throw new Error(data.error?.message || `Request failed (${r.status})`);
  return data;
}

export const whatsappLink = (text: string) =>
  `https://wa.me/${SITE.whatsappNumber}?text=${encodeURIComponent(text)}`;

/** Indian mobile: optional +91 / 0 prefix, then 10 digits starting 6-9. */
export function isIndianPhone(input: string): boolean {
  const digits = input.replace(/[\s-]/g, "");
  return /^(?:\+91|91|0)?[6-9]\d{9}$/.test(digits);
}

/** Format rupees the Indian way: 1850000 -> ₹18,50,000 */
export function formatINR(n: number): string {
  return "₹" + new Intl.NumberFormat("en-IN").format(n);
}
