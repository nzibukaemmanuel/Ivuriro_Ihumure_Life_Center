import { TestBed } from '@angular/core/testing';
import { EMPTY_FILTER, ListFilter, ListFilterValue, filterRows, localDay } from './list-filter';

interface Row { name: string; at: string | null }
const rows: Row[] = [
  { name: 'Grace Akello IIL-000001', at: '2026-12-01T08:00:00Z' },
  { name: 'Samuel Ssekandi IIL-000002', at: '2026-12-03T08:00:00Z' },
  { name: 'Esther Nabirye IIL-000003', at: null },
];
const by = (f: Partial<ListFilterValue>) => filterRows(rows, { ...EMPTY_FILTER, ...f }, (r) => r.name, (r) => r.at).map((r) => r.name.split(' ')[0]);

describe('filterRows', () => {
  it('keeps everything when nothing is chosen', () => expect(by({})).toHaveLength(3));
  it('matches any case, any word order, and all words', () => {
    expect(by({ text: 'akello grace' })).toEqual(['Grace']);
    expect(by({ text: 'iil-0000' })).toHaveLength(3);
    expect(by({ text: 'grace samuel' })).toEqual([]);
  });
  it('keeps rows inside the date range, both ends included, and drops rows with no date', () => {
    expect(by({ from: '2026-12-01', to: '2026-12-03' })).toEqual(['Grace', 'Samuel']);
    expect(by({ from: '2026-12-02' })).toEqual(['Samuel']);
    expect(by({ to: '2026-12-01' })).toEqual(['Grace']);
  });
  it('combines text and dates', () => expect(by({ text: 'samuel', from: '2026-12-01', to: '2026-12-01' })).toEqual([]));
  it('turns a timestamp into a calendar day, and leaves a day alone', () => {
    expect(localDay('2026-12-04')).toBe('2026-12-04');
    expect(localDay('not a date')).toBe('');
    expect(localDay(null)).toBe('');
  });
});

describe('ListFilter', () => {
  function setup(dates = true) {
    const fixture = TestBed.createComponent(ListFilter);
    fixture.componentRef.setInput('dates', dates);
    fixture.detectChanges();
    const seen: ListFilterValue[] = [];
    fixture.componentInstance.changed.subscribe((v) => seen.push(v));
    return { fixture, seen, el: fixture.nativeElement as HTMLElement };
  }

  it('reports what is typed and picked, and Clear empties it', () => {
    const { fixture, seen, el } = setup();
    const q = el.querySelector('input[type=search]') as HTMLInputElement;
    q.value = 'akello';
    q.dispatchEvent(new Event('input'));
    const from = el.querySelector('input[type=date]') as HTMLInputElement;
    from.value = '2026-12-01';
    from.dispatchEvent(new Event('change'));
    expect(seen.at(-1)).toEqual({ text: 'akello', from: '2026-12-01', to: '' });
    fixture.detectChanges();
    (el.querySelector('button.clear') as HTMLButtonElement).click();
    expect(seen.at(-1)).toEqual(EMPTY_FILTER);
    fixture.detectChanges();
    expect(el.querySelector('button.clear')).toBeNull();
  });

  it('shows date boxes only when asked', () => {
    expect(setup(true).el.querySelectorAll('input[type=date]')).toHaveLength(2);
    TestBed.resetTestingModule();
    expect(setup(false).el.querySelectorAll('input[type=date]')).toHaveLength(0);
  });
});
