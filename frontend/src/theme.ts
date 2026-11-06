import type { ThemeConfig } from 'antd'

export const coffeeTheme: ThemeConfig = {
  token: {
    colorPrimary: '#d50032',
    colorInfo: '#1677ff',
    colorText: '#202020',
    colorTextSecondary: '#777777',
    colorBorder: '#dedede',
    colorBgLayout: '#ffffff',
    colorError: '#d50032',
    fontFamily: "'Be Vietnam Pro', 'Segoe UI', sans-serif",
    borderRadius: 0,
    controlHeight: 44,
    controlHeightLG: 48,
  },
  components: {
    Form: { verticalLabelPadding: '0 0 8px', itemMarginBottom: 0 },
    Table: { headerBg: '#f7f7f7', headerColor: '#333333', rowHoverBg: '#fff5f7' },
    Tabs: { horizontalItemGutter: 0 },
  },
}
