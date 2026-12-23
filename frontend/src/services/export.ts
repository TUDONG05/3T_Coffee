export type CsvCell = string | number | boolean | null | undefined

const FORMULA_START = /^[=+\-@]/

/** Forces a value such as a phone number to stay text in Excel (keeps its leading zero). */
export const asText = (value: string | null | undefined) => (value ? `\t${value}` : '')

function cell(value: CsvCell): string {
  let text = value === null || value === undefined ? '' : String(value)
  // A user-controlled text starting with = + - @ would run as a formula when opened in Excel.
  if (typeof value === 'string' && FORMULA_START.test(text)) text = `'${text}`
  return /[",\r\n\t]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text
}

/** CSV with a BOM so Excel reads the Vietnamese text as UTF-8. */
export function toCsv(rows: CsvCell[][]): string {
  return '\uFEFF' + rows.map((row) => row.map(cell).join(',')).join('\r\n')
}

export function downloadCsv(filename: string, rows: CsvCell[][]) {
  const url = URL.createObjectURL(new Blob([toCsv(rows)], { type: 'text/csv;charset=utf-8;' }))
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

export function exportFilename(name: string, now = new Date()) {
  const pad = (value: number) => String(value).padStart(2, '0')
  return `3t-coffee-${name}-${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}.csv`
}

export function formatDateTime(value: string | null | undefined) {
  return value ? new Date(value).toLocaleString('vi-VN') : ''
}

/** Reads every page of a paginated admin list (the servers cap a page at 100 rows). */
export async function fetchAllPages<T>(
  fetchPage: (page: number, size: number) => Promise<{ content: T[]; totalPages?: number; totalElements: number }>,
): Promise<T[]> {
  const size = 100
  const rows: T[] = []
  for (let page = 0; ; page += 1) {
    const result = await fetchPage(page, size)
    rows.push(...result.content)
    const pages = result.totalPages ?? Math.ceil(result.totalElements / size)
    if (page + 1 >= pages || result.content.length === 0) return rows
  }
}
