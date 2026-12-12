import { createFileRoute, Link } from "@tanstack/react-router";
import { pageHead } from "@/lib/seo";
import { LegalPage } from "@/components/site/LegalPage";
import { SITE } from "@/lib/site";

export const Route = createFileRoute("/terms")({
  head: () => pageHead("/terms", "Terms of use", "The terms for using the EventFlow app and service."),
  component: Page,
});

function Page() {
  const n = SITE.name;
  const c = SITE.company;
  return (
    <LegalPage title="Terms of use" hindi="EventFlow ऐप और सेवा इस्तेमाल करने की शर्तें।">
      <section>
        <h2>1. The service</h2>
        <p>{n} is provided by {c} to venues for running bookings, bills, staff tasks and family updates. You can use it only with an account or code given to you by a venue.</p>
      </section>
      <section>
        <h2>2. Your account</h2>
        <ul>
          <li>Keep your password, PIN and one-time codes to yourself. Tell your venue at once if your phone is lost.</li>
          <li>Use only your own account and phone. Sign-in is tied to the phone you used.</li>
          <li>The app will not run on rooted or tampered phones.</li>
        </ul>
      </section>
      <section>
        <h2>3. Acceptable use</h2>
        <p>Do not misuse the app: no attempts to get into other people's or other venues' data, no overloading or attacking the service, no reverse engineering to get around security, and no unlawful, false or offensive content (including photos).</p>
      </section>
      <section>
        <h2>4. The venue's data</h2>
        <p>Bookings, bills, staff and accounts entered by a venue belong to that venue. The venue is responsible for having permission to enter personal data about its guests and staff. We handle it as described in the <Link to="/privacy">privacy policy</Link>.</p>
      </section>
      <section>
        <h2>5. Bills, payments and taxes</h2>
        <p>Invoices and receipts are produced from what the venue enters. The venue is responsible for prices, GST and payments. {n} does not take or hold payments.</p>
      </section>
      <section>
        <h2>6. Availability</h2>
        <p>We work to keep the service running and your data safe, but the service is provided “as is”. We may change or pause features, and will tell venues about important changes.</p>
      </section>
      <section>
        <h2>7. Liability</h2>
        <p>To the extent the law allows, {c} is not liable for indirect losses, or for losses caused by information entered wrongly, by sharing your sign-in, or by events outside our control.</p>
      </section>
      <section>
        <h2>8. Ending use</h2>
        <p>A venue can turn off your access at any time. We may suspend accounts that break these terms. You can ask for your data to be deleted on the <Link to="/delete-account">account deletion page</Link>.</p>
      </section>
      <section>
        <h2>9. Law</h2>
        <p>These terms are governed by the laws of India. Courts in Bihar, India have jurisdiction.</p>
      </section>
      <section>
        <h2>10. Contact</h2>
        <p><a href={`mailto:${SITE.supportEmail}`}>{SITE.supportEmail}</a></p>
      </section>
    </LegalPage>
  );
}
