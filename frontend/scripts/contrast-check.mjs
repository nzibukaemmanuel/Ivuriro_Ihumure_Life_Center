// Checks the colour pairs the stylesheets rely on against WCAG AA (4.5:1 for text, 3:1 for borders and icons).
//   node scripts/contrast-check.mjs
// The values here are copied from src/styles.scss; keep the two in step. Exits with 1 if any pair falls short.
const lum = (hex) => {
  const [r, g, b] = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255).map((c) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4));
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};
const ratio = (a, b) => { const [x, y] = [lum(a), lum(b)].sort((p, q) => q - p); return (x + 0.05) / (y + 0.05); };

export const THEMES = {
  light: {
    bg: '#f4f6fb', surface: '#ffffff', hover: '#f8fafd', soft: '#e8f0fe', unread: '#eef4ff',
    text: '#1f2a44', text2: '#4a566e', text3: '#586279',
    primary: '#2559c4', onPrimary: '#ffffff', primaryText: '#1d4fd8', primaryHover: '#1e4aa8',
    borderStrong: '#7a869c', border: '#e8ecf3',
    errorBg: '#fdecec', errorText: '#991b1b', warnBg: '#fff3e0', warnText: '#92400e', okBg: '#e6f6ec', okText: '#146c35', red: '#b91c1c', amber: '#92400e', green: '#146c35',
    pill: { green: ['#e6f6ec', '#146c35'], blue: ['#e8f0fe', '#1d4fd8'], orange: ['#fff3e0', '#8a4a00'], gray: ['#eef0f4', '#4a566e'] },
    tones: { blue: ['#1d4fd8', '#e3ecfd'], green: ['#146c35', '#e2f4e8'], sky: ['#0b6290', '#dff1fb'], violet: ['#6d28d9', '#efe9fd'], amber: ['#8a4a00', '#fdeccf'], pink: ['#be185d', '#fde7f1'] },
  },
  dark: {
    bg: '#0f1626', surface: '#172036', hover: '#1d2742', soft: '#1d2b4d', unread: '#1d2b4d',
    text: '#e6ebf5', text2: '#b6c0d6', text3: '#9ca8c1',
    primary: '#6b9bff', onPrimary: '#0b1220', primaryText: '#9bbcff', primaryHover: '#8fb2ff',
    borderStrong: '#6f7c99', border: '#2a3550',
    errorBg: '#3a1c20', errorText: '#fca5a5', warnBg: '#3a2c14', warnText: '#fcd34d', okBg: '#143324', okText: '#86efac', red: '#fca5a5', amber: '#fcd34d', green: '#86efac',
    pill: { green: ['#143324', '#86efac'], blue: ['#1d2b4d', '#9bbcff'], orange: ['#3a2c14', '#fcd34d'], gray: ['#2a3550', '#c3cce0'] },
    tones: { blue: ['#9bbcff', '#1f2f55'], green: ['#86efac', '#143324'], sky: ['#7dd3fc', '#10344a'], violet: ['#c4b5fd', '#2e2552'], amber: ['#fcd34d', '#3a2c14'], pink: ['#f9a8d4', '#41223a'] },
  },
};

const pairs = (t) => {
  const out = [];
  for (const bg of ['bg', 'surface', 'hover', 'soft', 'unread']) {
    for (const fg of ['text', 'text2', 'text3', 'primaryText', 'red', 'amber', 'green']) out.push([`${fg} on ${bg}`, t[fg], t[bg], 4.5]);
  }
  out.push(['on-primary on primary', t.onPrimary, t.primary, 4.5], ['on-primary on primary hover', t.onPrimary, t.primaryHover, 4.5]);
  out.push(['error text on error bg', t.errorText, t.errorBg, 4.5], ['warn text on warn bg', t.warnText, t.warnBg, 4.5], ['ok text on ok bg', t.okText, t.okBg, 4.5]);
  out.push(['input border on surface', t.borderStrong, t.surface, 3], ['input border on bg', t.borderStrong, t.bg, 3]);
  for (const [name, [bg, fg]] of Object.entries(t.pill)) out.push([`pill ${name}`, fg, bg, 4.5]);
  for (const [name, [fg, bg]] of Object.entries(t.tones)) {
    out.push([`tone ${name} on its soft`, fg, bg, 4.5], [`tone ${name} on surface`, fg, t.surface, 4.5]);
  }
  return out;
};

let failed = 0;
for (const [name, t] of Object.entries(THEMES)) {
  for (const [label, fg, bg, need] of pairs(t)) {
    const r = ratio(fg, bg);
    if (r < need) { failed++; console.log(`FAIL ${name}: ${label}  ${fg} on ${bg} = ${r.toFixed(2)} (needs ${need})`); }
  }
}
console.log(failed ? `\n${failed} pair(s) below the minimum.` : 'Every pair meets WCAG AA in both themes.');
process.exitCode = failed ? 1 : 0;
