import { useState } from 'react'
import { Button, message } from 'antd'
import { DownloadOutlined } from '@ant-design/icons'
import { getError } from './ui'
import { downloadCsv, exportFilename, type CsvCell } from '../services/export'

/** Downloads the rows built by `load` as an Excel-readable CSV file. */
export default function ExportButton({ name, load }: { name: string; load: () => Promise<CsvCell[][]> }) {
  const [busy, setBusy] = useState(false)
  async function run() {
    setBusy(true)
    try {
      const rows = await load()
      if (rows.length <= 1) message.info('Chưa có dữ liệu để xuất.')
      else downloadCsv(exportFilename(name), rows)
    } catch (failure) {
      message.error(getError(failure))
    } finally {
      setBusy(false)
    }
  }
  return <Button icon={<DownloadOutlined />} loading={busy} onClick={run}>Xuất Excel</Button>
}
