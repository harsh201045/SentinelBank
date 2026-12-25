/** The fine line pattern of banknotes. It is hard to copy, so banks have printed it for 200 years. */
const RINGS = [
  { radius: 58, wave: 26, petals: 7, lines: 10 },
  { radius: 118, wave: 34, petals: 12, lines: 12 },
  { radius: 182, wave: 24, petals: 18, lines: 9 },
];

const LINES = RINGS.flatMap(({ radius, wave, petals, lines }) =>
  Array.from({ length: lines }, (_, line) => {
    const shift = (line / lines) * Math.PI * 2;
    const steps = petals * 16;
    const points = Array.from({ length: steps }, (_, step) => {
      const angle = (step / steps) * Math.PI * 2;
      const r = radius + wave * Math.cos(petals * angle + shift);
      return `${(r * Math.cos(angle)).toFixed(1)} ${(r * Math.sin(angle)).toFixed(1)}`;
    });
    return `M${points.join('L')}Z`;
  }));

export function Rosette({ className }: { className?: string }) {
  return (
    <svg className={`rosette ${className ?? ''}`} viewBox="-210 -210 420 420" aria-hidden="true">
      {LINES.map((line, i) => <path key={i} d={line} />)}
    </svg>
  );
}
