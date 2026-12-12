import { Link } from "@tanstack/react-router";
import { useEffect, useState } from "react";
import { Menu, X } from "lucide-react";
import { useLang, useT } from "@/lib/i18n";

export function Header() {
  const t = useT();
  const { lang, setLang } = useLang();
  const [open, setOpen] = useState(false);
  const [scrolled, setScrolled] = useState(false);

  // Clear over the hero photo, solid once the page scrolls.
  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 40);
    onScroll();
    window.addEventListener("scroll", onScroll, { passive: true });
    return () => window.removeEventListener("scroll", onScroll);
  }, []);

  const nav = [
    { to: "/features", label: t("Features", "सुविधाएँ") },
    { to: "/pricing", label: t("Pricing", "कीमत") },
    { to: "/families", label: t("For families", "परिवारों के लिए") },
    { to: "/workers", label: t("For workers", "कर्मचारियों के लिए") },
    { to: "/security", label: t("Security", "सुरक्षा") },
  ] as const;
  const solid = scrolled || open;

  return (
    <header className={`fixed inset-x-0 top-0 z-30 transition-[background-color,box-shadow] duration-300 ${solid ? "bg-background/90 shadow-[0_1px_0_var(--color-border)] backdrop-blur-md" : ""}`}>
      <div className={`mx-auto flex max-w-7xl items-center justify-between gap-4 px-5 transition-[padding] duration-300 ${solid ? "py-3" : "py-5"}`}>
        <Link to="/" className="flex items-center gap-2.5" aria-label={t("EventFlow home", "EventFlow होम")}>
          <img src="/favicon.svg" alt="" width={32} height={32} />
          <span className="font-display text-2xl leading-none">EventFlow</span>
        </Link>
        <nav aria-label={t("Main", "मुख्य")} className="hidden items-center gap-7 lg:flex">
          {nav.map((n) => (
            <Link key={n.to} to={n.to} className="text-[0.95rem] text-foreground/80 transition hover:text-foreground" activeProps={{ className: "!text-accent" }}>
              {n.label}
            </Link>
          ))}
        </nav>
        <div className="flex items-center gap-2">
          <div role="group" aria-label={t("Language", "भाषा")} className="flex rounded-full border border-border bg-background/40 p-0.5 text-sm backdrop-blur">
            {(["en", "hi"] as const).map((l) => (
              <button
                key={l}
                type="button"
                onClick={() => setLang(l)}
                aria-pressed={lang === l}
                lang={l}
                className={`rounded-full px-3 py-1 transition ${lang === l ? "bg-foreground text-background" : "text-foreground/75 hover:text-foreground"}`}
              >
                {l === "en" ? "EN" : "हिंदी"}
              </button>
            ))}
          </div>
          <Link to="/contact" className="hidden rounded-full bg-primary px-5 py-2 font-semibold text-primary-foreground transition hover:brightness-105 sm:inline-flex">
            {t("Book a demo", "डेमो बुक करें")}
          </Link>
          <button
            type="button"
            className="grid size-10 place-items-center rounded-full border border-border lg:hidden"
            onClick={() => setOpen(!open)}
            aria-expanded={open}
            aria-label={open ? t("Close menu", "मेन्यू बंद करें") : t("Open menu", "मेन्यू खोलें")}
          >
            {open ? <X size={18} /> : <Menu size={18} />}
          </button>
        </div>
      </div>
      {open && (
        <nav aria-label={t("Mobile", "मोबाइल")} className="mx-5 mb-4 flex flex-col border-t border-border pt-3 lg:hidden animate-in fade-in slide-in-from-top-2 duration-200">
          {nav.map((n) => (
            <Link key={n.to} to={n.to} onClick={() => setOpen(false)} className="py-3 font-display text-2xl">
              {n.label}
            </Link>
          ))}
          <Link to="/download" onClick={() => setOpen(false)} className="py-3 font-display text-2xl">
            {t("Get the app", "ऐप पाएँ")}
          </Link>
          <Link to="/contact" onClick={() => setOpen(false)} className="mt-3 rounded-full bg-primary px-4 py-3 text-center font-semibold text-primary-foreground">
            {t("Book a demo", "डेमो बुक करें")}
          </Link>
        </nav>
      )}
    </header>
  );
}
