import type * as React from 'react'
import type { TableColumnsType } from 'antd'

/** Tags every body cell with its column title so a narrow screen can show each row as a labelled card. */
export function cardColumns<T>(columns: TableColumnsType<T>): TableColumnsType<T> {
  return columns.map((column) => {
    if (typeof column.title !== 'string') return column
    const label = column.title
    return {
      ...column,
      onCell: (record: T, index?: number) => ({ ...column.onCell?.(record, index), 'data-label': label }) as React.TdHTMLAttributes<HTMLElement>,
    }
  })
}
