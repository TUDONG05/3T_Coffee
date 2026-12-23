import { useLiveSearch } from '../hooks/useLiveSearch'
import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { Avatar, Button, Empty, Input, Modal, Select, Table, Tag } from 'antd'
import type { TableColumnsType } from 'antd'
import ExportButton from '../components/ExportButton'
import { cardColumns } from '../services/table'
import { asText, fetchAllPages, formatDateTime } from '../services/export'
import { ReloadOutlined, SearchOutlined } from '@ant-design/icons'
import { Notice, getError } from '../components/ui'
import { useAuth } from '../context/AuthContext'
import type { Account, AccountPage } from '../types'

const pageSize = 10
const roleLabels: Record<Account['role'], string> = { ADMIN: 'Quản trị viên', CUSTOMER: 'Khách hàng' }

type AccountAction = { account: Account; kind: 'status'; status: Account['status'] }
  | { account: Account; kind: 'role'; role: Account['role'] }

export default function CustomersPage() {
  const { api, session } = useAuth()
  const [search, setSearch] = useState('')
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(0)
  const [version, setVersion] = useState(0)
  const [roleFilter, setRoleFilter] = useState('')
  const [statusFilter, setStatusFilter] = useState('')
  const [data, setData] = useState<AccountPage | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')
  const [selected, setSelected] = useState<AccountAction | null>(null)
  const [saving, setSaving] = useState(false)
  const [modalError, setModalError] = useState('')

  useLiveSearch(search, query, setQuery, setPage)

  async function loadExportRows() {
    const accounts = await fetchAllPages((exportPage, size) => {
      const params = new URLSearchParams({ q: query, role: roleFilter, status: statusFilter, page: String(exportPage), size: String(size) })
      return api.request<AccountPage>(`/users?${params}`)
    })
    return [
      ['Mã', 'Họ tên', 'Email', 'Số điện thoại', 'Địa chỉ', 'Vai trò', 'Trạng thái', 'Ngày tạo'],
      ...accounts.map((account) => [
        account.id, account.fullName, account.email, asText(account.phone), account.deliveryAddress ?? '',
        account.role === 'ADMIN' ? 'Quản trị' : 'Khách hàng', account.status === 'ACTIVE' ? 'Hoạt động' : 'Đã khóa', formatDateTime(account.createdAt),
      ]),
    ]
  }

  useEffect(() => {
    let cancelled = false
    setLoading(true); setError('')
    const params = new URLSearchParams({ q: query, role: roleFilter, status: statusFilter, page: String(page), size: String(pageSize) })
    api.request<AccountPage>(`/users?${params}`).then((result) => {
      if (!cancelled) {
        if (page > 0 && !result.content.length) setPage(page - 1)
        else setData(result)
      }
    }).catch((failure: unknown) => { if (!cancelled) setError(getError(failure)) })
      .finally(() => { if (!cancelled) setLoading(false) })
    return () => { cancelled = true }
  }, [api, query, roleFilter, statusFilter, page, version])

  function find(event: FormEvent) {
    event.preventDefault()
    setPage(0); setQuery(search.trim()); setVersion((value) => value + 1)
  }

  function selectAction(action: AccountAction) {
    setModalError('')
    setSelected(action)
  }

  async function saveAction() {
    if (!selected || saving) return
    setSaving(true); setModalError(''); setSuccess('')
    try {
      const { account } = selected
      if (selected.kind === 'role') {
        await api.request(`/users/${account.id}/role`, { method: 'PUT', body: { role: selected.role } })
        setSuccess(`Đã gán quyền ${roleLabels[selected.role]} cho ${account.email}.`)
      } else {
        await api.request(`/users/${account.id}/status`, { method: 'PUT', body: { status: selected.status } })
        setSuccess(`Đã ${selected.status === 'LOCKED' ? 'khóa' : 'mở khóa'} tài khoản ${account.email}.`)
      }
      setSelected(null)
      setVersion((value) => value + 1)
    } catch (failure) { setModalError(getError(failure)) }
    finally { setSaving(false) }
  }

  const columns: TableColumnsType<Account> = [
    { title: 'Khách hàng', key: 'customer', width: '23%', render: (_, account) => <div className="table-user"><Avatar>{account.fullName?.trim().charAt(0).toUpperCase() || 'K'}</Avatar><div><strong>{account.fullName || 'Chưa cập nhật'}{account.id === session?.user.id && <Tag>Bạn</Tag>}</strong><span>{account.email}</span></div></div> },
    { title: 'Số điện thoại', dataIndex: 'phone', width: '13%', render: (value: string | null) => value || <span className="muted">Chưa cập nhật</span> },
    { title: 'Địa chỉ nhận hàng', dataIndex: 'deliveryAddress', width: '17%', className: 'address-cell', render: (value: string | null) => value || <span className="muted">Chưa cập nhật</span> },
    { title: 'Vai trò', dataIndex: 'role', width: '15%', render: (value: Account['role'], account) => <Select<Account['role']>
      aria-label={`Vai trò của ${account.fullName || account.email}`}
      value={value}
      disabled={account.id === session?.user.id || saving}
      title={account.id === session?.user.id ? 'Không thể đổi quyền của chính bạn' : undefined}
      style={{ width: '100%', minWidth: 125 }}
      options={Object.entries(roleLabels).map(([role, label]) => ({ value: role, label }))}
      onChange={(role) => { if (role !== value) selectAction({ account, kind: 'role', role }) }}
    /> },
    { title: 'Trạng thái', dataIndex: 'status', width: '11%', render: (value: Account['status']) => <Tag color={value === 'ACTIVE' ? 'success' : 'error'}>{value === 'ACTIVE' ? 'Hoạt động' : 'Đã khóa'}</Tag> },
    { title: 'Ngày tạo', dataIndex: 'createdAt', width: '11%', render: (value: string) => new Intl.DateTimeFormat('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh' }).format(new Date(value.endsWith('Z') ? value : `${value}Z`)) },
    { title: 'Thao tác', key: 'actions', width: '10%', render: (_, account) => {
      const self = account.id === session?.user.id
      return <Button size="small" danger={account.status === 'ACTIVE'} disabled={self} title={self ? 'Không thể khóa tài khoản của chính bạn' : undefined} onClick={() => selectAction({ account, kind: 'status', status: account.status === 'ACTIVE' ? 'LOCKED' : 'ACTIVE' })}>{account.status === 'ACTIVE' ? 'Khóa' : 'Mở khóa'}</Button>
    } },
  ]

  return <>
    <h1 id="page-title" className="sr-only" tabIndex={-1}>Tài khoản khách hàng</h1>
    {success && <Notice kind="success">{success}</Notice>}
    <section className="content-card customers-card">

      <form className="search-form" onSubmit={find} role="search">
        <label className="sr-only" htmlFor="customer-search">Tìm tài khoản theo tên hoặc email</label>
        <Input id="customer-search" value={search} prefix={<SearchOutlined/>} allowClear onChange={(event) => { setSearch(event.target.value); if (!event.target.value) { setQuery(''); setPage(0) } }} placeholder="Tìm theo họ tên hoặc email…" maxLength={150}/>
        <Select aria-label="Lọc theo vai trò" value={roleFilter} style={{ minWidth: 150 }} onChange={(value) => { setRoleFilter(value); setPage(0) }}
          options={[{ value: '', label: 'Tất cả vai trò' }, ...Object.entries(roleLabels).map(([role, label]) => ({ value: role, label }))]}/>
        <Select aria-label="Lọc theo trạng thái" value={statusFilter} style={{ minWidth: 150 }} onChange={(value) => { setStatusFilter(value); setPage(0) }}
          options={[{ value: '', label: 'Tất cả trạng thái' }, { value: 'ACTIVE', label: 'Hoạt động' }, { value: 'LOCKED', label: 'Đã khóa' }]}/>
        <Button loading={loading} icon={<ReloadOutlined/>} onClick={() => setVersion((value) => value + 1)}>Làm mới</Button>
        <ExportButton name="tai-khoan" load={loadExportRows} />
      </form>
      {error ? <div className="table-message"><Notice persist>{error}</Notice><Button onClick={() => setVersion((value) => value + 1)}>Thử lại</Button></div> : <Table<Account>
        className="customers-table card-table"
        rowKey="id"
        columns={cardColumns(columns)}
        dataSource={data?.content ?? []}
        loading={loading}
        tableLayout="fixed"
        locale={{ emptyText: <Empty description={query || roleFilter || statusFilter ? 'Chưa tìm thấy tài khoản phù hợp' : 'Chưa có tài khoản'}>{(query || roleFilter || statusFilter) && <Button onClick={() => { setSearch(''); setQuery(''); setRoleFilter(''); setStatusFilter(''); setPage(0) }}>Xem tất cả tài khoản</Button>}</Empty> }}
        pagination={{ current: page + 1, pageSize, total: data?.totalElements ?? 0, showSizeChanger: false, disabled: loading, onChange: (value) => setPage(value - 1), showTotal: (total, range) => `Hiển thị ${range[0]}–${range[1]} trên ${total} tài khoản` }}
      />}
    </section>
    <Modal
      open={selected !== null}
      title={selected?.kind === 'role' ? 'Gán quyền tài khoản' : selected?.status === 'LOCKED' ? 'Khóa tài khoản này?' : 'Mở khóa tài khoản này?'}
      onCancel={() => { if (!saving) setSelected(null) }}
      onOk={() => void saveAction()}
      confirmLoading={saving}
      closable={!saving}
      keyboard={!saving}
      mask={{ closable: !saving }}
      cancelText="Hủy"
      cancelButtonProps={{ disabled: saving }}
      okText={selected?.kind === 'role' ? 'Xác nhận gán quyền' : selected?.status === 'LOCKED' ? 'Xác nhận khóa' : 'Xác nhận mở khóa'}
      okButtonProps={{ danger: selected?.kind === 'status' && selected.status === 'LOCKED', disabled: saving }}
    >
      {selected && <>
        <div className="dialog-account"><strong>{selected.account.fullName}</strong><span>{selected.account.email}</span></div>
        {selected.kind === 'role' ? <>
          <p>Quyền hiện tại: <Tag>{roleLabels[selected.account.role]}</Tag></p>
          <p>Quyền mới: <Tag color={selected.role === 'ADMIN' ? 'gold' : 'default'}>{roleLabels[selected.role]}</Tag></p>
          <p>{selected.role === 'ADMIN' ? 'Tài khoản sẽ có quyền quản trị toàn bộ hệ thống.' : 'Tài khoản sẽ mất quyền quản trị.'} Người dùng cần đăng nhập lại để áp dụng quyền mới.</p>
        </> : <p>{selected.status === 'LOCKED' ? 'Tài khoản sẽ không thể đăng nhập và các phiên gia hạn sẽ bị thu hồi.' : 'Tài khoản sẽ có thể đăng nhập trở lại.'}</p>}
        {modalError && <Notice>{modalError}</Notice>}
      </>}
    </Modal>
  </>
}
