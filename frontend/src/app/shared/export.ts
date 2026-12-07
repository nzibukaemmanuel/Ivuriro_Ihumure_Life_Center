import { toCsv } from './csv';
import { toXlsx } from './xlsx';

export type ExportFormat = 'csv' | 'xlsx' | 'pdf';
export type ExportCell = string | number | null | undefined;
export type ExportRows = readonly (readonly ExportCell[])[];

export const EXPORT_FORMATS: readonly { value: ExportFormat; label: string; icon: string }[] = [
  { value: 'xlsx', label: 'Excel (.xlsx)', icon: 'table_view' },
  { value: 'pdf', label: 'PDF (.pdf)', icon: 'picture_as_pdf' },
  { value: 'csv', label: 'CSV (.csv)', icon: 'csv' },
];

/** `name-2026-12-06` (no extension), the same date stamp for every format. */
export function exportName(base: string, now = new Date()): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${base}-${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

function save(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}

/** `patient-list` becomes `Patient list`; the date stamp is dropped. */
function titleOf(name: string): string {
  const base = name.replace(/-\d{4}-\d{2}-\d{2}$/, '').replace(/-/g, ' ');
  return base.charAt(0).toUpperCase() + base.slice(1);
}

/**
 * Saves the table in the chosen format. The PDF library is loaded only when someone asks for a PDF, so it costs
 * nothing for everyone else.
 */
export async function downloadTable(format: ExportFormat, name: string, headers: readonly string[], rows: ExportRows): Promise<void> {
  if (format === 'csv') {
    save(new Blob(['﻿', toCsv(headers, rows)], { type: 'text/csv;charset=utf-8' }), `${name}.csv`);
    return;
  }
  if (format === 'xlsx') {
    const bytes = toXlsx(titleOf(name), headers, rows);
    save(new Blob([bytes.buffer as ArrayBuffer], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }), `${name}.xlsx`);
    return;
  }
  const [{ jsPDF }, { default: autoTable }] = await Promise.all([import('jspdf'), import('jspdf-autotable')]);
  const doc = new jsPDF({ orientation: headers.length > 6 ? 'landscape' : 'portrait', unit: 'pt', format: 'a4' });
  doc.setFontSize(14);
  doc.text(titleOf(name), 40, 40);
  doc.setFontSize(9);
  doc.setTextColor(110);
  doc.text(`IHUMURE LIFE CENTER · printed ${new Date().toLocaleString()} · ${rows.length} row${rows.length === 1 ? '' : 's'}`, 40, 56);
  autoTable(doc, {
    startY: 68,
    head: [[...headers]],
    body: rows.map((r) => r.map((c) => (c === null || c === undefined ? '' : String(c)))),
    styles: { fontSize: 8, cellPadding: 4 },
    headStyles: { fillColor: [30, 95, 116], textColor: 255 },
    alternateRowStyles: { fillColor: [244, 247, 249] },
    margin: { left: 40, right: 40 },
    didDrawPage: () => {
      const page = doc.getNumberOfPages();
      doc.setFontSize(8);
      doc.text(`Page ${page}`, doc.internal.pageSize.getWidth() - 70, doc.internal.pageSize.getHeight() - 20);
    },
  });
  doc.save(`${name}.pdf`);
}
