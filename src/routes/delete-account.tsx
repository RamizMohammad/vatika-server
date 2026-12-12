import { createFileRoute } from "@tanstack/react-router";
import { useState, type FormEvent } from "react";
import { CheckCircle2 } from "lucide-react";
import { pageHead } from "@/lib/seo";
import { LegalPage } from "@/components/site/LegalPage";
import { SITE, postApi } from "@/lib/site";

export const Route = createFileRoute("/delete-account")({
  head: () => pageHead("/delete-account", "Delete your account", "How to delete your EventFlow account and data, what is deleted and what is kept."),
  component: Page,
});

const field = "w-full rounded-xl border border-border bg-background/60 px-4 py-3 text-foreground placeholder:text-muted-foreground focus:border-primary focus:outline-none";
const label = "grid gap-1.5 text-sm font-semibold text-foreground/85";

function Page() {
  const [state, setState] = useState<"idle" | "sending" | "ok" | "error">("idle");
  const [message, setMessage] = useState("");

  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (state === "sending") return;
    const d = Object.fromEntries(new FormData(e.currentTarget)) as Record<string, string>;
    setState("sending");
    try {
      const r = await postApi("/public/account-deletion", {
        name: d["name"], contact: d["contact"], role: d["role"],
        venue: d["venue"] || null, details: d["details"] || null, website: d["website"] || null,
      });
      setMessage(r.message || "Request received.");
      setState("ok");
    } catch (err) {
      setMessage(err instanceof Error ? err.message : "Something went wrong.");
      setState("error");
    }
  }

  return (
    <LegalPage title={`Delete your ${SITE.name} account and data`} hindi="अपना अकाउंट और डेटा हटाने का तरीका। हम 30 दिनों में पूरा करते हैं।">
      <section>
        <h2>How to ask</h2>
        <ul>
          <li><strong>Venue team</strong>: in the app, Settings → Me → Sign out, then ask your venue owner to turn off your account, or use the form below.</li>
          <li><strong>Workers and families</strong>: ask the venue that gave you your code, or use the form below.</li>
          <li><strong>By email</strong>: write to <a href={`mailto:${SITE.supportEmail}`}>{SITE.supportEmail}</a> from the email or with the phone number on your account.</li>
        </ul>
        <p>We confirm it is you with a one-time code sent to your phone or email, and finish within 30 days.</p>
      </section>

      <section>
        <h2>What is deleted</h2>
        <ul>
          <li>Your name, phone number, email, password, PIN and worker photo.</li>
          <li>Your sign-ins and phone links (you are signed out everywhere).</li>
          <li>Photos you uploaded that are not part of a venue's records.</li>
        </ul>
      </section>

      <section>
        <h2>What is kept, and for how long</h2>
        <ul>
          <li>Bills, receipts and payment records that Indian tax and accounting law requires the venue to keep (generally up to 8 years). Your name in them stays, everything else about you is removed.</li>
          <li>Security logs for up to 1 year.</li>
        </ul>
      </section>

      <section id="request">
        <h2>Request deletion</h2>
        <div className="mt-5 rounded-3xl border border-border bg-muted/50 p-6 backdrop-blur md:p-8">
          {state === "ok" ? (
            <p role="status" className="flex items-start gap-3 text-lg">
              <CheckCircle2 className="mt-1 size-5 shrink-0 text-accent" />
              {message}
            </p>
          ) : (
            <form onSubmit={submit} className="grid gap-5 md:grid-cols-2">
              <input name="website" tabIndex={-1} autoComplete="off" aria-hidden className="hidden" />
              <label className={label}>
                Your name
                <input required minLength={2} name="name" autoComplete="name" className={field} />
              </label>
              <label className={label}>
                Phone number or email on the account
                <input required minLength={5} name="contact" autoComplete="tel" className={field} />
              </label>
              <label className={label}>
                Venue name
                <input name="venue" className={field} />
              </label>
              <label className={label}>
                I am
                <select required name="role" defaultValue="" className={field}>
                  <option value="" disabled>Choose</option>
                  <option value="owner">Venue owner</option>
                  <option value="staff">Manager or accountant</option>
                  <option value="worker">Worker</option>
                  <option value="family">Family / client</option>
                </select>
              </label>
              <label className={`${label} md:col-span-2`}>
                Anything else (optional)
                <textarea name="details" rows={3} className={field} />
              </label>
              {state === "error" && <p role="alert" className="text-sindoor md:col-span-2">{message}</p>}
              <button disabled={state === "sending"} className="rounded-full bg-primary px-7 py-3 font-semibold text-primary-foreground transition hover:brightness-105 disabled:opacity-60 md:justify-self-start">
                {state === "sending" ? "Sending…" : "Send request"}
              </button>
            </form>
          )}
        </div>
      </section>
    </LegalPage>
  );
}
