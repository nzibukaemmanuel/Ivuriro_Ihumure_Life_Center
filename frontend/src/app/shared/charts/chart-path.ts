export interface Point {
  x: number;
  y: number;
}

/** Maps values onto an SVG box (y grows downward) with equal horizontal spacing. */
export function scalePoints(
  values: readonly number[],
  box: { left: number; top: number; width: number; height: number },
  range: { min: number; max: number },
): Point[] {
  const span = range.max - range.min || 1;
  const stepX = values.length > 1 ? box.width / (values.length - 1) : 0;
  return values.map((v, i) => ({
    x: box.left + i * stepX,
    y: box.top + box.height - ((v - range.min) / span) * box.height,
  }));
}

/** Smooth curve through the points (Catmull-Rom converted to cubic Béziers). */
export function smoothPath(points: readonly Point[]): string {
  if (points.length === 0) return '';
  const f = (n: number) => n.toFixed(2);
  let d = `M${f(points[0].x)},${f(points[0].y)}`;
  for (let i = 0; i < points.length - 1; i++) {
    const p0 = points[i - 1] ?? points[i];
    const p1 = points[i];
    const p2 = points[i + 1];
    const p3 = points[i + 2] ?? p2;
    const c1 = { x: p1.x + (p2.x - p0.x) / 6, y: p1.y + (p2.y - p0.y) / 6 };
    const c2 = { x: p2.x - (p3.x - p1.x) / 6, y: p2.y - (p3.y - p1.y) / 6 };
    d += ` C${f(c1.x)},${f(c1.y)} ${f(c2.x)},${f(c2.y)} ${f(p2.x)},${f(p2.y)}`;
  }
  return d;
}
