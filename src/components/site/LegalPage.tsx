import { Link } from "@tanstack/react-router";
import type { ReactNode } from "react";
import { useT } from "@/lib/i18n";
import { SITE } from "@/lib/site";

/**
 * Calm, readable layout for the legal and help pages (privacy, terms, account deletion, support).
 * The text is in English, as the binding version; a one-line Hindi summary sits under the title.
 */
export function LegalPage({ title, hindi, updated = true, toc, children }: { title: string; hindi?: string; updated?: boolean; toc?: { id: string; label: string }[]; children: ReactNode }) {
  const t = useT();
  const links = [
    { to: SITE.legal.privacy, en: "Privacy policy", hi: "प्राइवेसी पॉलिसी" },
    { to: SITE.legal.terms, en: "Terms of use", hi: "उपयोग की शर्तें" },
    { to: SITE.legal.deleteAccount, en: "Delete my account", hi: "अकाउंट हटाएँ" },
    { to: SITE.legal.support, en: "Help and support", hi: "मदद" },
  ] as const;
  return (
    <div className="relative isolate overflow-hidden">
      <div aria-hidden className="pointer-events-none absolute -top-40 right-[-10%] -z-10 size-[34rem] rounded-full bg-primary/15 blur-3xl" />
      <div className="mx-auto grid max-w-7xl gap-12 px-5 pb-24 pt-36 md:pt-44 lg:grid-cols-[240px_1fr] lg:gap-16">
        <aside className="lg:sticky lg:top-28 lg:self-start">
          <img src="/brand/eventflow-app-icon.svg" alt="" width={44} height={44} className="rounded-xl" />
          <nav aria-label={t("Legal and help", "कानूनी और मदद")} className="mt-6 flex flex-wrap gap-2 lg:flex-col lg:gap-1">
            {links.map((l) => (
              <Link
                key={l.to}
                to={l.to}
                className="rounded-full border border-border px-4 py-2 text-sm text-muted-foreground transition hover:text-foreground lg:rounded-xl lg:border-transparent lg:px-3"
                activeProps={{ className: "!border-primary !text-foreground lg:!bg-muted" }}
              >
                {t(l.en, l.hi)}
              </Link>
            ))}
          </nav>
          {toc && toc.length > 0 && (
            <div className="mt-8 hidden lg:block">
              <p className="eyebrow">{t("On this page", "इस पेज पर")}</p>
              <ul className="mt-3 space-y-1.5 text-sm">
                {toc.map((x) => (
                  <li key={x.id}>
                    <a href={`#${x.id}`} className="text-muted-foreground transition hover:text-foreground">{x.label}</a>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </aside>
        <article className="legal max-w-3xl">
          <p className="eyebrow">{SITE.name} · {SITE.company}</p>
          <h1 className="mt-3 text-[clamp(2.5rem,5vw,4.25rem)] leading-[1]">{title}</h1>
          {hindi && <p className="mt-4 text-lg text-muted-foreground" lang="hi">{hindi}</p>}
          {updated && <p className="mt-3 text-sm text-muted-foreground">Effective {SITE.legalEffective}</p>}
          <div className="mt-10 space-y-10 text-[1.05rem] leading-relaxed text-foreground/90 [&_a]:text-accent [&_a]:underline [&_a]:underline-offset-4 [&_h2]:font-display [&_h2]:text-3xl [&_h2]:text-foreground [&_h2]:scroll-mt-28 [&_li]:mt-2 [&_p]:mt-3 [&_strong]:text-foreground [&_table]:mt-4 [&_table]:w-full [&_td]:border-t [&_td]:border-border [&_td]:py-3 [&_td]:pr-4 [&_td]:align-top [&_th]:pb-2 [&_th]:pr-4 [&_th]:text-left [&_th]:text-sm [&_th]:font-semibold [&_th]:text-muted-foreground [&_ul]:mt-3 [&_ul]:list-disc [&_ul]:pl-5">
            {children}
          </div>
        </article>
      </div>
    </div>
  );
}
