import type { ThemeConfig } from 'antd'

export const coffeeTheme: ThemeConfig = {
  token: {
    colorPrimary: '#d50032',
    colorInfo: '#a70028',
    colorLink: '#a70028',
    colorLinkHover: '#82001f',
    colorText: '#202020',
    colorTextSecondary: '#5f5f5f',
    colorTextDisabled: '#5f5f5f',
    colorBgContainerDisabled: '#f3f1ef',
    colorBorder: '#dedede',
    colorBgLayout: '#ffffff',
    colorError: '#b8002b',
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
