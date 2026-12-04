import { scalePoints, smoothPath } from './chart-path';

describe('chart-path', () => {
  const box = { left: 10, top: 5, width: 100, height: 50 };

  it('spreads points evenly and inverts y so larger values sit higher', () => {
    const pts = scalePoints([0, 50, 100], box, { min: 0, max: 100 });
    expect(pts.map((p) => p.x)).toEqual([10, 60, 110]);
    expect(pts.map((p) => p.y)).toEqual([55, 30, 5]);
  });

  it('handles a flat series and a single value without NaN', () => {
    const flat = scalePoints([7, 7, 7], box, { min: 7, max: 7 });
    expect(flat.every((p) => Number.isFinite(p.y))).toBe(true);
    expect(scalePoints([3], box, { min: 0, max: 10 })[0].x).toBe(10);
  });

  it('builds a cubic path that passes through every point', () => {
    const pts = scalePoints([10, 40, 20], box, { min: 0, max: 50 });
    const d = smoothPath(pts);
    expect(d.startsWith('M10.00,')).toBe(true);
    expect(d.match(/C/g)).toHaveLength(2);
    expect(d.endsWith(`${pts[2].x.toFixed(2)},${pts[2].y.toFixed(2)}`)).toBe(true);
  });

  it('returns an empty path for no points', () => {
    expect(smoothPath([])).toBe('');
  });
});
