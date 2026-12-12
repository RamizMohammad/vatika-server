import type { ReactNode } from "react";

export function PageHero({ eyebrow, title, sub, image, children }: { eyebrow: string; title: string; sub: string; image: string; children?: ReactNode }) {
  return (
    <section className="relative isolate overflow-hidden">
      <img src={image} alt="" className="ef-drift absolute inset-0 -z-10 h-full w-full object-cover" fetchPriority="high" />
      <div className="shade-bottom absolute inset-0 -z-10" />
      <div className="absolute inset-y-0 left-0 -z-10 w-3/4 bg-gradient-to-r from-background/70 to-transparent" />
      <div className="mx-auto max-w-7xl px-5 pb-16 pt-44 md:pb-24 md:pt-56">
        <p className="eyebrow">{eyebrow}</p>
        <h1 className="mt-3 max-w-4xl text-[clamp(2.75rem,6vw,5.25rem)] leading-[0.98]">{title}</h1>
        <p className="mt-5 max-w-xl text-lg text-foreground/85 md:text-xl">{sub}</p>
        {children && <div className="mt-8 flex flex-wrap gap-3">{children}</div>}
      </div>
    </section>
  );
}

export function Section({
  id,
  eyebrow,
  title,
  sub,
  children,
  className,
}: {
  id?: string | undefined;
  eyebrow?: string | undefined;
  title: string;
  sub?: string | undefined;
  children: ReactNode;
  className?: string | undefined;
}) {
  return (
    <section id={id} className={`mx-auto max-w-7xl scroll-mt-24 px-5 py-20 md:py-28 ${className ?? ""}`}>
      {eyebrow && <p className="eyebrow">{eyebrow}</p>}
      <h2 className="text-title mt-2 max-w-3xl">{title}</h2>
      {sub && <p className="mt-5 max-w-2xl text-lg text-muted-foreground">{sub}</p>}
      <div className="mt-12">{children}</div>
    </section>
  );
}
