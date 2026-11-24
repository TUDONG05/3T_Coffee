import { useLiveSearch } from '../hooks/useLiveSearch'
import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { Avatar, Button, Empty, Input, Modal, Table, Tag } from 'antd'
import type { TableColumnsType } from 'antd'
import { ReloadOutlined, SearchOutlined } from '@ant-design/icons'
import { Notice, getError } from '../components/ui'
import { useAuth } from '../context/AuthContext'
import type { Account, AccountPage } from '../types'

const pageSize = 10

export default function CustomersPage() {
  const { api, session } = useAuth()
  const [search, setSearch] = useState('')
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(0)
  const [version, setVersion] = useState(0)
  const [data, setData] = useState<AccountPage | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')
  const [selected, setSelected] = useState<Account | null>(null)
  const [saving, setSaving] = useState(false)
  const [modalError, setModalError] = useState('')

  useLiveSearch(search, query, setQuery, setPage)

  useEffect(() => {
    let cancelled = false
    setLoading(true); setError('')
    const params = new URLSearchParams({ q: query, page: String(page), size: String(pageSize) })
    api.request<AccountPage>(`/users?${params}`).then((result) => {
      if (!cancelled) {
        if (page > 0 && !result.content.length) setPage(page - 1)
        else setData(result)
      }
    }).catch((failure: unknown) => { if (!cancelled) setError(getError(failure)) })
      .finally(() => { if (!cancelled) setLoading(false) })
    return () => { cancelled = true }
  }, [api, query, page, version])

  function find(event: FormEvent) {
    event.preventDefault()
    setPage(0); setQuery(search.trim()); setVersion((value) => value + 1)
  }

  async function changeStatus() {
    if (!selected || saving) return
    setSaving(true); setModalError(''); setSuccess('')
    const status = selected.status === 'ACTIVE' ? 'LOCKED' : 'ACTIVE'
    try {
      await api.request(`/users/${selected.id}/status`, { method: 'PUT', body: { status } })
      setSuccess(`Đã ${status === 'LOCKED' ? 'khóa' : 'mở khóa'} tài khoản ${selected.email}.`)
      setSelected(null)
      setVersion((value) => value + 1)
    } catch (failure) { setModalError(getError(failure)) }
    finally { setSaving(false) }
  }

  const columns: TableColumnsType<Account> = [
    { title: 'Khách hàng', key: 'customer', width: '26%', render: (_, account) => <div className="table-user"><Avatar>{account.fullName?.trim().charAt(0).toUpperCase() || 'K'}</Avatar><div><strong>{account.fullName || 'Chưa cập nhật'}{account.id === session?.user.id && <Tag>Bạn</Tag>}</strong><span>{account.email}</span></div></div> },
    { title: 'Số điện thoại', dataIndex: 'phone', width: '13%', render: (value: string | null) => value || <span className="muted">Chưa cập nhật</span> },
    { title: 'Địa chỉ nhận hàng', dataIndex: 'deliveryAddress', width: '17%', className: 'address-cell', render: (value: string | null) => value || <span className="muted">Chưa cập nhật</span> },
    { title: 'Vai trò', dataIndex: 'role', width: '12%', render: (value: string) => <Tag color={value === 'ADMIN' ? 'gold' : 'default'}>{value === 'ADMIN' ? 'Quản trị viên' : 'Khách hàng'}</Tag> },
    { title: 'Trạng thái', dataIndex: 'status', width: '11%', render: (value: Account['status']) => <Tag color={value === 'ACTIVE' ? 'success' : 'error'}>{value === 'ACTIVE' ? 'Hoạt động' : 'Đã khóa'}</Tag> },
    { title: 'Ngày tạo', dataIndex: 'createdAt', width: '11%', render: (value: string) => new Intl.DateTimeFormat('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh' }).format(new Date(value.endsWith('Z') ? value : `${value}Z`)) },
    { title: 'Thao tác', key: 'actions', width: '10%', render: (_, account) => <Button size="small" danger={account.status === 'ACTIVE'} disabled={account.id === session?.user.id} title={account.id === session?.user.id ? 'Không thể khóa tài khoản của chính bạn' : undefined} onClick={() => { setModalError(''); setSelected(account) }}>{account.status === 'ACTIVE' ? 'Khóa' : 'Mở khóa'}</Button> },
  ]

  return <>
    <h1 id="page-title" className="sr-only" tabIndex={-1}>Tài khoản khách hàng</h1>
    {success && <Notice kind="success">{success}</Notice>}
    <section className="content-card customers-card">

      <form className="search-form" onSubmit={find} role="search">
        <label className="sr-only" htmlFor="customer-search">Tìm tài khoản theo tên hoặc email</label>
        <Input id="customer-search" value={search} prefix={<SearchOutlined/>} allowClear onChange={(event) => { setSearch(event.target.value); if (!event.target.value) { setQuery(''); setPage(0) } }} placeholder="Tìm theo họ tên hoặc email…" maxLength={150}/>
        <Button loading={loading} icon={<ReloadOutlined/>} onClick={() => setVersion((value) => value + 1)}>Làm mới</Button>
      </form>
      {error ? <div className="table-message"><Notice>{error}</Notice><Button onClick={() => setVersion((value) => value + 1)}>Thử lại</Button></div> : <Table<Account>
        className="customers-table"
        rowKey="id"
        columns={columns}
        dataSource={data?.content ?? []}
        loading={loading}
        tableLayout="fixed"
        locale={{ emptyText: <Empty description={query ? 'Chưa tìm thấy tài khoản phù hợp' : 'Chưa có tài khoản'}>{query && <Button onClick={() => { setSearch(''); setQuery(''); setPage(0) }}>Xem tất cả tài khoản</Button>}</Empty> }}
        pagination={{ current: page + 1, pageSize, total: data?.totalElements ?? 0, showSizeChanger: false, disabled: loading, onChange: (value) => setPage(value - 1), showTotal: (total, range) => `Hiển thị ${range[0]}–${range[1]} trên ${total} tài khoản` }}
      />}
    </section>
    <Modal
      open={selected !== null}
      title={selected?.status === 'ACTIVE' ? 'Khóa tài khoản này?' : 'Mở khóa tài khoản này?'}
      onCancel={() => { if (!saving) setSelected(null) }}
      onOk={() => void changeStatus()}
      confirmLoading={saving}
      closable={!saving}
      keyboard={!saving}
      mask={{ closable: !saving }}
      cancelText="Hủy"
      cancelButtonProps={{ disabled: saving }}
      okText={selected?.status === 'ACTIVE' ? 'Xác nhận khóa' : 'Xác nhận mở khóa'}
      okButtonProps={{ danger: selected?.status === 'ACTIVE', disabled: saving }}
    >
      {selected && <><p>{selected.status === 'ACTIVE' ? 'Tài khoản sẽ không thể đăng nhập và các phiên gia hạn sẽ bị thu hồi.' : 'Tài khoản sẽ có thể đăng nhập trở lại.'}</p><div className="dialog-account"><strong>{selected.fullName}</strong><span>{selected.email}</span></div>{modalError && <Notice>{modalError}</Notice>}</>}
    </Modal>
  </>
}
