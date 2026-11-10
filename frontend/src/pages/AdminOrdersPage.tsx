import { useEffect, useState } from 'react'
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
import type { Order, OrderPage } from '../types'

const { Title, Text } = Typography

export default function AdminOrdersPage() {
  const { api } = useAuth()
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [orderData, setOrderData] = useState<OrderPage | null>(null)

  // Filters
  const [search, setSearch] = useState('')
  const [statusFilter, setStatusFilter] = useState<string>('')
  const [page, setPage] = useState(0)

  // Detail Modal
  const [detailOrder, setDetailOrder] = useState<Order | null>(null)

  // Status Edit Modal
  const [editingOrder, setEditingOrder] = useState<Order | null>(null)
  const [statusForm] = Form.useForm()
  const [submittingStatus, setSubmittingStatus] = useState(false)

  function fetchOrders() {
    setLoading(true)
    setError('')
    const params = new URLSearchParams()
    if (search.trim()) params.set('search', search.trim())
    if (statusFilter) params.set('status', statusFilter)
    params.set('page', String(page))
    params.set('size', '15')

    api.request<OrderPage>(`/orders/admin?${params.toString()}`)
      .then((res) => {
        setOrderData(res)
      })
      .catch((err) => {
        setError(getError(err))
      })
      .finally(() => {
        setLoading(false)
      })
  }

  useEffect(() => {
    fetchOrders()
  }, [api, page, statusFilter])

  function handleSearchSubmit() {
    setPage(0)
    fetchOrders()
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
    switch (status) {
      case 'PENDING':
        return <Tag color="gold">Chờ xử lý</Tag>
      case 'CONFIRMED':
        return <Tag color="blue">Đã xác nhận</Tag>
      case 'PREPARING':
        return <Tag color="cyan">Đang pha chế</Tag>
      case 'SHIPPING':
        return <Tag color="orange">Đang giao</Tag>
      case 'COMPLETED':
        return <Tag color="green">Hoàn thành</Tag>
      case 'CANCELLED':
        return <Tag color="red">Đã hủy</Tag>
      default:
        return <Tag>{status}</Tag>
    }
  }

  function getPaymentStatusTag(status: string) {
    if (status === 'PAID') {
      return <Tag color="success">Đã thanh toán</Tag>
    }
    return <Tag color="warning">Chưa thanh toán</Tag>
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
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 16 }}>
        <div>
          <Title level={3} style={{ margin: 0, fontWeight: 700 }}>Quản lý đơn hàng</Title>
          <Text type="secondary">Theo dõi, xác nhận và cập nhật tiến độ giao đồ uống</Text>
        </div>
        <Button icon={<ReloadOutlined />} onClick={fetchOrders}>Làm mới</Button>
      </div>

      {error && <Notice kind="error">{error}</Notice>}

      <Card style={{ marginBottom: 16 }}>
        <Row gutter={[16, 16]} align="middle">
          <Col xs={24} sm={12} md={8}>
            <Input
              placeholder="Tìm theo mã đơn, tên hoặc SĐT khách…"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              onPressEnter={handleSearchSubmit}
              prefix={<SearchOutlined style={{ color: '#aaa' }} />}
              allowClear
            />
          </Col>
          <Col xs={24} sm={8} md={6}>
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
          <Col xs={24} sm={4} md={4}>
            <Button
              type="primary"
              onClick={handleSearchSubmit}
              style={{ background: '#b3261e', borderColor: '#b3261e', width: '100%' }}
            >
              Tìm kiếm
            </Button>
          </Col>
        </Row>
      </Card>

      <Table
        dataSource={orderData?.content || []}
        columns={columns}
        rowKey="id"
        loading={loading}
        pagination={false}
      />

      {orderData && orderData.totalPages > 1 && (
        <div style={{ textAlign: 'right', marginTop: 16 }}>
          <Pagination
            current={page + 1}
            pageSize={15}
            total={orderData.totalElements}
            onChange={(p) => setPage(p - 1)}
            showSizeChanger={false}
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
