import { createFileRoute, Link } from "@tanstack/react-router";
import { pageHead } from "@/lib/seo";
import { LegalPage } from "@/components/site/LegalPage";
import { SITE } from "@/lib/site";

export const Route = createFileRoute("/privacy")({
  head: () => pageHead("/privacy", "Privacy policy", "What personal data the EventFlow app and server handle, why, and the choices you have."),
  component: Page,
});

const toc = [
  { id: "who", label: "Who uses the app" },
  { id: "collect", label: "What we collect" },
  { id: "permissions", label: "Phone permissions" },
  { id: "share", label: "Who can see your data" },
  { id: "security", label: "Security" },
  { id: "retention", label: "How long we keep data" },
  { id: "rights", label: "Your choices and rights" },
  { id: "children", label: "Children" },
  { id: "contact", label: "Contact" },
];

const rows: [string, string, string][] = [
  ["Name, mobile number, email (optional)", "Everyone", "Sign-in with one-time codes (OTP), contacting you about your booking or work."],
  ["Password (stored only as a one-way hash)", "Venue team", "Sign-in."],
  ["Live photo taken once in the app", "Full-time workers", "So the venue can confirm who is signed in as the worker. It is not used for face recognition."],
  ["Task proof photos, bill and receipt photos, generator (DG) photos", "Venue team and workers", "Showing that work is done and keeping accounts. Location and other photo metadata are removed on upload."],
  ["Booking details: dates, events, guests, rooms, bills, payments, dues", "Families and the venue", "Running the booking and producing invoices and receipts."],
  ["Staff pay, vendor bills, cash book (“Hisaab”)", "Venue team", "The venue's own accounts."],
  ["Device identifier created by the app, phone model, app version", "Everyone", "Keeping your sign-in tied to your phone and signing out stolen or old phones."],
  ["IP address and sign-in events", "Everyone", "Security: stopping password guessing and abuse."],
];

function Page() {
  return (
    <LegalPage title="Privacy policy" hindi="हम कौन सा डेटा रखते हैं, क्यों रखते हैं, और आप क्या चुन सकते हैं।" toc={toc}>
      <p>
        {SITE.name} (“the app”) helps a venue — a banquet hall, wedding lawn or guest house — run its bookings, bills, staff tasks and family
        updates. This policy explains what personal data the app and its server handle, why, and the choices you have. The venue that invited
        you (“the venue”) decides how it uses the app; {SITE.company} (“we”) runs the app and its server for the venue.
      </p>

      <section id="who">
        <h2>Who uses the app</h2>
        <ul>
          <li><strong>Venue team</strong> (owner, manager, accountant): run bookings, bills, staff and reports.</li>
          <li><strong>Workers</strong>: see and finish the tasks given to them.</li>
          <li><strong>Families / clients</strong>: follow the progress, photos and payments of their own booking.</li>
        </ul>
        <p>Accounts are created only by a venue. Nobody can sign up on their own.</p>
      </section>

      <section id="collect">
        <h2>What we collect</h2>
        <div className="overflow-x-auto">
          <table>
            <thead><tr><th>Data</th><th>Whose</th><th>Why</th></tr></thead>
            <tbody>
              {rows.map(([d, w, y]) => (
                <tr key={d}><td>{d}</td><td className="whitespace-nowrap">{w}</td><td>{y}</td></tr>
              ))}
            </tbody>
          </table>
        </div>
        <p>We do <strong>not</strong> collect your location, contacts, call logs, SMS, other apps' data or advertising IDs.</p>
        <p>The app shows no ads and contains no third-party analytics or tracking SDKs.</p>
      </section>

      <section id="permissions">
        <h2>Phone permissions</h2>
        <ul>
          <li><strong>Camera</strong>: only when you take a photo in the app (worker photo, task proof, bill photo).</li>
          <li><strong>Fingerprint / face unlock</strong>: handled entirely by your phone. We never receive your fingerprint or face data.</li>
          <li><strong>Internet and network state</strong>: talking to the server and showing “no internet”.</li>
        </ul>
      </section>

      <section id="share">
        <h2>Who can see your data</h2>
        <ul>
          <li>Only people at your venue, according to the access the owner gives them. Each venue's data is kept apart on the server; one venue cannot see another's.</li>
          <li>Families see only their own booking: progress per team, approved photos and, if the venue shares them, payments. They do not see worker names or internal notes.</li>
          <li>Our service providers, only to run the app: hosting and database, file storage, and message delivery for one-time codes (SMS, WhatsApp, email). They may not use your data for anything else.</li>
          <li>Authorities, only when the law requires it.</li>
        </ul>
        <p>We do not sell or rent personal data and do not share it for advertising.</p>
      </section>

      <section id="security">
        <h2>Security</h2>
        <ul>
          <li>All traffic between the app and the server is encrypted (HTTPS/TLS). The app refuses unencrypted connections.</li>
          <li>Sign-in tokens are stored encrypted on your phone, are tied to that phone, and are never included in phone backups.</li>
          <li>Passwords and PINs are stored only as strong one-way hashes. One-time codes expire in minutes and allow only a few tries.</li>
          <li>The app does not run on rooted or tampered phones, to protect the venue's data.</li>
        </ul>
      </section>

      <section id="retention">
        <h2>How long we keep data</h2>
        <ul>
          <li>Booking, bill and payment records: as long as the venue uses the app, and afterwards as long as Indian tax and accounting law requires (generally up to 8 years).</li>
          <li>Family access ends automatically 30 days after the last day of the booking (the venue may change this).</li>
          <li>One-time worker codes end on the booking's last day.</li>
          <li>Sign-in records and security logs: up to 1 year.</li>
          <li>When a venue stops using {SITE.name}, its data is deleted within 90 days, apart from records the law requires us to keep.</li>
        </ul>
      </section>

      <section id="rights">
        <h2>Your choices and rights</h2>
        <p>
          You can ask to see, correct or delete your personal data. Ask your venue, use the <Link to="/delete-account">account deletion page</Link>, or
          email <a href={`mailto:${SITE.supportEmail}`}>{SITE.supportEmail}</a>. We answer within 30 days. These rights include those under India's
          Digital Personal Data Protection Act, 2023.
        </p>
      </section>

      <section id="children">
        <h2>Children</h2>
        <p>
          The app is a business tool for adults. It is not meant for anyone under 18, and we do not knowingly collect children's data. Guest counts and
          names in a booking are entered by the venue, not by children.
        </p>
      </section>

      <section>
        <h2>Changes</h2>
        <p>If we change this policy we update the date at the top, and for important changes we tell venues in the app.</p>
      </section>

      <section id="contact">
        <h2>Contact</h2>
        <p>
          {SITE.company}, {SITE.address}. Email: <a href={`mailto:${SITE.supportEmail}`}>{SITE.supportEmail}</a>.
        </p>
      </section>
    </LegalPage>
  );
}
