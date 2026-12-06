import { csvName, toCsv } from './csv';

describe('toCsv', () => {
  it('writes a header and rows, quoting commas, quotes and line breaks', () => {
    expect(toCsv(['Name', 'Note'], [['Akello, Grace', 'said "hi"'], ['Sam', 'line1\nline2']])).toBe('Name,Note\r\n"Akello, Grace","said ""hi"""\r\nSam,"line1\nline2"\r\n');
  });
  it('leaves empty cells empty and numbers as numbers', () => {
    expect(toCsv(['a', 'b', 'c'], [[null, undefined, 5000]])).toBe('a,b,c\r\n,,5000\r\n');
  });
  it('stops spreadsheet formulas but keeps real negative numbers', () => {
    expect(toCsv(['x'], [['=SUM(A1)'], ['+1+1'], ['@cmd'], ['-5'], ['-2.5'], ['- bad']])).toBe("x\r\n'=SUM(A1)\r\n'+1+1\r\n'@cmd\r\n-5\r\n-2.5\r\n'- bad\r\n");
  });
  it('names the file with the day', () => expect(csvName('debtors', new Date(2026, 11, 6))).toBe('debtors-2026-12-06.csv'));
});
