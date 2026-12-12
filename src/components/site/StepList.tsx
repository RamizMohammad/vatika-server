/** A real sequence of steps (numbered), and a list of "if you see this, do this" fixes. */
export function StepList({ steps }: { steps: string[] }) {
  return (
    <ol className="grid gap-x-12 md:grid-cols-2">
      {steps.map((s, i) => (
        <li key={s} className="flex items-baseline gap-5 border-t border-border py-6">
          <span className="font-display text-4xl leading-none text-primary">{i + 1}</span>
          <span className="text-lg">{s}</span>
        </li>
      ))}
    </ol>
  );
}

export function FixList({ items }: { items: [string, string][] }) {
  return (
    <dl className="divide-y divide-border border-y border-border">
      {items.map(([problem, fix]) => (
        <div key={problem} className="grid gap-2 py-6 md:grid-cols-[1fr_1.2fr] md:gap-12">
          <dt className="font-display text-2xl text-sindoor">{problem}</dt>
          <dd className="text-lg text-foreground/85">{fix}</dd>
        </div>
      ))}
    </dl>
  );
}
