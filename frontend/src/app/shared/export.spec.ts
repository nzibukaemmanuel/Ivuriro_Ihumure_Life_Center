import { TestBed } from '@angular/core/testing';
import { exportName } from './export';
import { toXlsx, zipStore } from './xlsx';
import { ExportMenu } from './ui/export-menu';

const decoder = new TextDecoder();

/** Reads the file names and contents back out of a stored zip, to prove the bytes are a real archive. */
function unzip(bytes: Uint8Array): Map<string, string> {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const eocd = bytes.length - 22;
  expect(view.getUint32(eocd, true)).toBe(0x06054b50);
  const count = view.getUint16(eocd + 10, true);
  let at = view.getUint32(eocd + 16, true);
  const out = new Map<string, string>();
  for (let i = 0; i < count; i++) {
    expect(view.getUint32(at, true)).toBe(0x02014b50);
    const size = view.getUint32(at + 20, true);
    const nameLength = view.getUint16(at + 28, true);
    const local = view.getUint32(at + 42, true);
    const name = decoder.decode(bytes.subarray(at + 46, at + 46 + nameLength));
    const dataStart = local + 30 + view.getUint16(local + 26, true) + view.getUint16(local + 28, true);
    out.set(name, decoder.decode(bytes.subarray(dataStart, dataStart + size)));
    at += 46 + nameLength;
  }
  return out;
}

describe('xlsx', () => {
  it('writes a zip that holds every part of a workbook', () => {
    const files = unzip(toXlsx('Debtors', ['Patient', 'Owes (UGX)'], [['Grace Akello', 30000]]));
    expect([...files.keys()]).toEqual(['[Content_Types].xml', '_rels/.rels', 'xl/workbook.xml', 'xl/_rels/workbook.xml.rels', 'xl/styles.xml', 'xl/worksheets/sheet1.xml']);
    expect(files.get('xl/workbook.xml')).toContain('name="Debtors"');
  });

  it('keeps numbers as numbers and text as text, and never as a formula', () => {
    const sheet = unzip(toXlsx('S', ['A', 'B'], [['=SUM(1,1)', 1250], ['a & <b>', null]])).get('xl/worksheets/sheet1.xml') ?? '';
    expect(sheet).toContain('<v>1250</v>');
    expect(sheet).toContain('=SUM(1,1)</t>');
    expect(sheet).not.toContain('<f>');
    expect(sheet).toContain('a &amp; &lt;b&gt;');
  });

  it('survives accents and a stored zip round-trip', () => {
    const files = unzip(zipStore([{ name: 'é.txt', data: new TextEncoder().encode('Nzibuka — ñ') }]));
    expect(files.get('é.txt')).toBe('Nzibuka — ñ');
  });

  it('cuts a long sheet name to the 31 characters Excel allows and removes forbidden ones', () => {
    const workbook = unzip(toXlsx('Report: 2026/12 — a very very long sheet title here', ['A'], [])).get('xl/workbook.xml') ?? '';
    const name = /name="([^"]*)"/.exec(workbook)?.[1] ?? '';
    expect(name.length).toBeLessThanOrEqual(31);
    expect(name).not.toMatch(/[:/]/);
  });
});

describe('exportName', () => {
  it('adds the date and no extension', () => {
    expect(exportName('debtors', new Date(2026, 11, 6))).toBe('debtors-2026-12-06');
  });
});

describe('ExportMenu', () => {
  it('offers Excel, PDF and CSV and reports the one chosen', () => {
    const fixture = TestBed.createComponent(ExportMenu);
    const chosen: string[] = [];
    fixture.componentInstance.chosen.subscribe((f) => chosen.push(f));
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    (el.querySelector('button.export') as HTMLButtonElement).click();
    fixture.detectChanges();
    const items = Array.from(el.querySelectorAll('[role=menuitem]'));
    expect(items.map((i) => i.textContent?.trim())).toEqual(['table_viewExcel (.xlsx)', 'picture_as_pdfPDF (.pdf)', 'csvCSV (.csv)']);
    (items[1] as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(chosen).toEqual(['pdf']);
    expect(el.querySelector('[role=menu]')).toBeNull();
  });
});
