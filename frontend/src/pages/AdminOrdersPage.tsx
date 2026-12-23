import { useLiveSearch } from '../hooks/useLiveSearch'
import { useEffect, useRef, useState } from 'react'
import {
  Button,
  Card,
  Col,
  Descriptions,
  Form,
  Input,
  Modal,
  Pagination,
  Row,
  Select,
  Space,
  Table,
  Tag,
  Typography,
  message,
} from 'antd'
import type { ColumnsType } from 'antd/es/table'
import {
  EditOutlined,
  EyeOutlined,
  ReloadOutlined,
  SearchOutlined,
} from '@ant-design/icons'
import { Notice, getError } from '../components/ui'
import { useAuth } from '../context/AuthContext'
import OrderStatusTag from '../components/orders/OrderStatusTag'
import ExportButton from '../components/ExportButton'
import { cardColumns } from '../services/table'
import { ORDER_STATUSES, PAYMENT_STATUSES } from '../services/orders'
import { asText, fetchAllPages, formatDateTime } from '../services/export'
import type { Order, OrderPage } from '../types'

const { Text } = Typography

export default function AdminOrdersPage() {
  const { api } = useAuth()
  const requestId = useRef(0)
  useEffect(() => () => { requestId.current += 1 }, [api])
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [orderData, setOrderData] = useState<OrderPage | null>(null)

  // Filters
  const [search, setSearch] = useState('')
  const [query, setQuery] = useState('')
  const [attempt, setAttempt] = useState(0)
  const [statusFilter, setStatusFilter] = useState<string>('')
  const [page, setPage] = useState(0)

  // Detail Modal
  const [detailOrder, setDetailOrder] = useState<Order | null>(null)

  // Status Edit Modal
  const [editingOrder, setEditingOrder] = useState<Order | null>(null)
  const [statusForm] = Form.useForm()
  const [submittingStatus, setSubmittingStatus] = useState(false)

  useLiveSearch(search, query, setQuery, setPage)

  function fetchOrders() {
    const currentRequest = ++requestId.current
    setLoading(true)
    setError('')
    const params = new URLSearchParams()
    if (query) params.set('search', query)
    if (statusFilter) params.set('status', statusFilter)
    params.set('page', String(page))
    params.set('size', '15')

    api.request<OrderPage>(`/orders/admin?${params.toString()}`)
      .then((res) => {
        if (currentRequest !== requestId.current) return
        setOrderData(res)
      })
      .catch((err) => {
        if (currentRequest !== requestId.current) return
        setError(getError(err))
      })
      .finally(() => {
        if (currentRequest !== requestId.current) return
        setLoading(false)
      })
  }

  useEffect(() => {
    fetchOrders()
  }, [api, page, statusFilter, query, attempt])

  async function loadExportRows() {
    const orders = await fetchAllPages((exportPage, size) => {
      const params = new URLSearchParams()
      if (query) params.set('search', query)
      if (statusFilter) params.set('status', statusFilter)
      params.set('page', String(exportPage))
      params.set('size', String(size))
      return api.request<OrderPage>(`/orders/admin?${params.toString()}`)
    })
    return [
      ['Mã đơn', 'Ngày đặt', 'Khách hàng', 'Số điện thoại', 'Địa chỉ giao', 'Các món', 'Tạm tính (VND)', 'Phí giao (VND)', 'Tổng (VND)', 'Thanh toán', 'Trạng thái thanh toán', 'Trạng thái đơn', 'Ghi chú'],
      ...orders.map((order) => [
        order.orderCode, formatDateTime(order.createdAt), order.customerName, asText(order.customerPhone), order.shippingAddress,
        order.items.map((item) => `${item.quantity} × ${item.productName}`).join('; '),
        order.subtotal, order.shippingFee, order.totalAmount, order.paymentMethod === 'COD' ? 'Tiền mặt (COD)' : 'VietQR',
        PAYMENT_STATUSES[order.paymentStatus]?.label ?? order.paymentStatus,
        ORDER_STATUSES.find((status) => status.value === order.status)?.label ?? order.status,
        order.notes ?? '',
      ]),
    ]
  }

  function handleSearchSubmit() {
    setPage(0)
    setQuery(search.trim())
    setAttempt(value => value + 1)
  }

  function openEditModal(order: Order) {
    setEditingOrder(order)
    statusForm.setFieldsValue({
      status: order.status,
      paymentStatus: order.paymentStatus,
    })
  }

  async function handleStatusUpdate(values: { status: string; paymentStatus: string }) {
    if (!editingOrder) return
    setSubmittingStatus(true)
    try {
      await api.request(`/orders/${editingOrder.id}/status`, {
        method: 'PUT',
        body: values,
      })
      message.success('Cập nhật trạng thái đơn hàng thành công!')
      setEditingOrder(null)
      fetchOrders()
    } catch (err) {
      message.error(getError(err))
    } finally {
      setSubmittingStatus(false)
    }
  }

  function getStatusTag(status: string) {
    return <OrderStatusTag status={status}/>
  }

  function getPaymentStatusTag(status: string) {
    return <OrderStatusTag status={status} payment/>
  }

  const columns: ColumnsType<Order> = [
    {
      title: 'Mã đơn',
      dataIndex: 'orderCode',
      key: 'orderCode',
      render: (code: string, record) => (
        <a
          onClick={() => setDetailOrder(record)}
          style={{ fontWeight: 600, color: '#b3261e' }}
        >
          {code}
        </a>
      ),
    },
    {
      title: 'Khách hàng',
      key: 'customer',
      render: (_, r) => (
        <div>
          <div style={{ fontWeight: 600 }}>{r.customerName}</div>
          <div style={{ fontSize: 12, color: '#888' }}>{r.customerPhone}</div>
        </div>
      ),
    },
    {
      title: 'Tổng tiền',
      dataIndex: 'totalAmount',
      key: 'totalAmount',
      align: 'right',
      render: (amount: number) => (
        <strong style={{ color: '#b3261e' }}>{amount.toLocaleString('vi-VN')} đ</strong>
      ),
    },
    {
      title: 'Phương thức',
      dataIndex: 'paymentMethod',
      key: 'paymentMethod',
      render: (method: string) => (
        <Tag>{method === 'VIETQR' ? 'VietQR' : 'Tiền mặt'}</Tag>
      ),
    },
    {
      title: 'Thanh toán',
      dataIndex: 'paymentStatus',
      key: 'paymentStatus',
      render: (ps: string) => getPaymentStatusTag(ps),
    },
    {
      title: 'Trạng thái',
      dataIndex: 'status',
      key: 'status',
      render: (status: string) => getStatusTag(status),
    },
    {
      title: 'Thời gian đặt',
      dataIndex: 'createdAt',
      key: 'createdAt',
      render: (date: string) => new Date(date).toLocaleString('vi-VN', {
        hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit', year: 'numeric'
      }),
    },
    {
      title: 'Thao tác',
      key: 'action',
      render: (_, record) => (
        <Space size="small">
          <Button
            size="small"
            icon={<EyeOutlined />}
            onClick={() => setDetailOrder(record)}
          >
            Chi tiết
          </Button>
          <Button
            size="small"
            type="primary"
            icon={<EditOutlined />}
            style={{ background: '#b3261e', borderColor: '#b3261e' }}
            onClick={() => openEditModal(record)}
          >
            Cập nhật
          </Button>
        </Space>
      ),
    },
  ]

  return (
    <div className="admin-orders-page">
      {error && <Notice kind="error">{error}</Notice>}

      <Card style={{ marginBottom: 16 }}>
        <Row gutter={[16, 16]} align="middle">
          <Col xs={24} sm={12} md={12}>
            <Input
              placeholder="Tìm theo mã đơn, tên hoặc SĐT khách…"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              onPressEnter={handleSearchSubmit}
              prefix={<SearchOutlined style={{ color: '#aaa' }} />}
              allowClear
            />
          </Col>
          <Col xs={24} sm={12} md={8}>
            <Select
              style={{ width: '100%' }}
              value={statusFilter}
              onChange={(val) => {
                setStatusFilter(val)
                setPage(0)
              }}
              options={[
                { label: 'Tất cả trạng thái', value: '' },
                { label: 'Chờ xử lý (PENDING)', value: 'PENDING' },
                { label: 'Đã xác nhận (CONFIRMED)', value: 'CONFIRMED' },
                { label: 'Đang pha chế (PREPARING)', value: 'PREPARING' },
                { label: 'Đang giao (SHIPPING)', value: 'SHIPPING' },
                { label: 'Hoàn thành (COMPLETED)', value: 'COMPLETED' },
                { label: 'Đã hủy (CANCELLED)', value: 'CANCELLED' },
              ]}
            />
          </Col>
          <Col xs={12} sm={12} md={4}>
            <Button block icon={<ReloadOutlined />} onClick={fetchOrders}>Làm mới</Button>
          </Col>
          <Col xs={12} sm={12} md={4}>
            <ExportButton name="don-hang" load={loadExportRows} />
          </Col>
        </Row>
      </Card>

      <Table
        dataSource={orderData?.content || []}
        columns={cardColumns(columns)}
        className="card-table"
        rowKey="id"
        loading={loading}
        pagination={false}
      />

      {orderData && (
        <div style={{ textAlign: 'right', marginTop: 16 }}>
          <Pagination
            current={page + 1}
            pageSize={15}
            total={orderData.totalElements}
            onChange={(p) => setPage(p - 1)}
            showSizeChanger={false}
            hideOnSinglePage={false}
            disabled={loading}
            showTotal={(total, range) => `Hiển thị ${range[0]}–${range[1]} trên ${total} đơn hàng`}
          />
        </div>
      )}

      {/* Order Details Modal */}
      {detailOrder && (
        <Modal
          open={!!detailOrder}
          onCancel={() => setDetailOrder(null)}
          footer={[
            <Button key="close" onClick={() => setDetailOrder(null)}>Đóng</Button>,
            <Button
              key="edit"
              type="primary"
              style={{ background: '#b3261e', borderColor: '#b3261e' }}
              onClick={() => {
                const target = detailOrder
                setDetailOrder(null)
                openEditModal(target)
              }}
            >
              Cập nhật trạng thái
            </Button>,
          ]}
          width={640}
          title={`Chi tiết đơn hàng: ${detailOrder.orderCode}`}
        >
          <Descriptions column={2} bordered size="small" style={{ marginBottom: 16 }}>
            <Descriptions.Item label="Mã đơn hàng">{detailOrder.orderCode}</Descriptions.Item>
            <Descriptions.Item label="Thời gian">{new Date(detailOrder.createdAt).toLocaleString('vi-VN')}</Descriptions.Item>
            <Descriptions.Item label="Khách hàng">{detailOrder.customerName}</Descriptions.Item>
            <Descriptions.Item label="Số điện thoại">{detailOrder.customerPhone}</Descriptions.Item>
            <Descriptions.Item label="Địa chỉ giao" span={2}>{detailOrder.shippingAddress}</Descriptions.Item>
            <Descriptions.Item label="Ghi chú" span={2}>{detailOrder.notes || 'Không có'}</Descriptions.Item>
            <Descriptions.Item label="Phương thức">{detailOrder.paymentMethod === 'VIETQR' ? 'Chuyển khoản VietQR' : 'Tiền mặt COD'}</Descriptions.Item>
            <Descriptions.Item label="Thanh toán">{getPaymentStatusTag(detailOrder.paymentStatus)}</Descriptions.Item>
            <Descriptions.Item label="Trạng thái đơn">{getStatusTag(detailOrder.status)}</Descriptions.Item>
            <Descriptions.Item label="Tổng tiền">
              <strong style={{ color: '#b3261e', fontSize: 16 }}>
                {detailOrder.totalAmount.toLocaleString('vi-VN')} đ
              </strong>
            </Descriptions.Item>
          </Descriptions>

          <Text strong style={{ display: 'block', marginBottom: 8 }}>Danh sách món đã đặt:</Text>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            {detailOrder.items.map((item) => (
              <div
                key={item.id}
                style={{
                  display: 'flex',
                  justifyContent: 'space-between',
                  padding: '8px 12px',
                  background: '#f9f9f9',
                  borderRadius: 6,
                }}
              >
                <div>
                  <strong>{item.productName}</strong> × {item.quantity}
                  {item.options ? <span style={{ color: '#888' }}> ({item.options})</span> : ''}
                </div>
                <div>
                  <strong>{item.subtotal.toLocaleString('vi-VN')} đ</strong>
                </div>
              </div>
            ))}
          </div>
        </Modal>
      )}

      {/* Edit Status Modal */}
      {editingOrder && (
        <Modal
          open={!!editingOrder}
          onCancel={() => setEditingOrder(null)}
          footer={null}
          title={`Cập nhật đơn hàng: ${editingOrder.orderCode}`}
        >
          <Form
            form={statusForm}
            layout="vertical"
            onFinish={handleStatusUpdate}
          >
            <Form.Item
              name="status"
              label="Trạng thái đơn hàng"
              rules={[{ required: true }]}
            >
              <Select
                options={[
                  { label: 'Chờ xử lý (PENDING)', value: 'PENDING' },
                  { label: 'Đã xác nhận (CONFIRMED)', value: 'CONFIRMED' },
                  { label: 'Đang pha chế (PREPARING)', value: 'PREPARING' },
                  { label: 'Đang giao hàng (SHIPPING)', value: 'SHIPPING' },
                  { label: 'Đã giao / Hoàn thành (COMPLETED)', value: 'COMPLETED' },
                  { label: 'Đã hủy (CANCELLED)', value: 'CANCELLED' },
                ]}
              />
            </Form.Item>

            <Form.Item
              name="paymentStatus"
              label="Trạng thái thanh toán"
              rules={[{ required: true }]}
            >
              <Select
                options={[
                  { label: 'Chưa thanh toán (UNPAID)', value: 'UNPAID' },
                  { label: 'Đã thanh toán (PAID)', value: 'PAID' },
                ]}
              />
            </Form.Item>

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10, marginTop: 20 }}>
              <Button onClick={() => setEditingOrder(null)}>Hủy</Button>
              <Button
                type="primary"
                htmlType="submit"
                loading={submittingStatus}
                style={{ background: '#b3261e', borderColor: '#b3261e' }}
              >
                Lưu thay đổi
              </Button>
            </div>
          </Form>
        </Modal>
      )}
    </div>
  )
}
