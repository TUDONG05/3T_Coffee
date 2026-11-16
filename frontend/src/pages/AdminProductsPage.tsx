import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { Button, Form, Image, Input, InputNumber, Modal, Pagination, Popconfirm, Select, Switch, Table, Tag } from 'antd'
import type { TableColumnsType } from 'antd'
import { PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons'
import { Icon, Notice, getError } from '../components/ui'
import { useAuth } from '../context/AuthContext'
import type { Category, Product, ProductPage } from '../types'

const PAGE_SIZE = 10

export default function AdminProductsPage() {
  const { api } = useAuth()
  const [categories, setCategories] = useState<Category[]>([])
  const [selectedCategory, setSelectedCategory] = useState<string>('')
  const [searchInput, setSearchInput] = useState<string>('')
  const [searchQuery, setSearchQuery] = useState<string>('')
  const [page, setPage] = useState<number>(0)
  const [productData, setProductData] = useState<ProductPage | null>(null)
  const [loading, setLoading] = useState<boolean>(true)
  const [error, setError] = useState<string>('')
  const [success, setSuccess] = useState<string>('')

  // Modal create/edit
  const [modalOpen, setModalOpen] = useState<boolean>(false)
  const [editingProduct, setEditingProduct] = useState<Product | null>(null)
  const [submitting, setSubmitting] = useState<boolean>(false)
  const [form] = Form.useForm()

  // Load categories once
  useEffect(() => {
    api.request<Category[]>('/categories', { auth: false })
      .then((data) => setCategories(data || []))
      .catch(() => {})
  }, [api])

  // Load admin products
  function loadProducts() {
    setLoading(true)
    setError('')

    const params = new URLSearchParams()
    if (selectedCategory) params.set('category', selectedCategory)
    if (searchQuery) params.set('q', searchQuery)
    params.set('page', String(page))
    params.set('size', String(PAGE_SIZE))

    api.request<ProductPage>(`/products/admin?${params.toString()}`)
      .then((res) => {
        setProductData(res)
      })
      .catch((err) => {
        setError(getError(err))
      })
      .finally(() => {
        setLoading(false)
      })
  }

  useEffect(() => {
    loadProducts()
  }, [api, selectedCategory, searchQuery, page])

  function handleSearch(e?: FormEvent) {
    if (e) e.preventDefault()
    setPage(0)
    setSearchQuery(searchInput.trim())
  }

  function openCreateModal() {
    setEditingProduct(null)
    form.resetFields()
    form.setFieldsValue({
      categoryId: categories[0]?.id,
      available: true,
      price: 30000,
      displayOrder: 1,
    })
    setModalOpen(true)
  }

  function openEditModal(record: Product) {
    setEditingProduct(record)
    const cat = categories.find((c) => c.slug === record.categorySlug)
    form.setFieldsValue({
      categoryId: record.categoryId || cat?.id || categories[0]?.id,
      name: record.name,
      slug: record.slug,
      price: record.price,
      imageUrl: record.imageUrl,
      description: record.description,
      available: record.available,
      displayOrder: record.displayOrder ?? 0,
    })
    setModalOpen(true)
  }

  async function handleFormSubmit() {
    try {
      const values = await form.validateFields()
      setSubmitting(true)
      setError('')
      setSuccess('')

      if (editingProduct) {
        await api.request(`/products/${editingProduct.id}`, {
          method: 'PUT',
          body: values,
        })
        setSuccess(`Đã cập nhật món "${values.name}".`)
      } else {
        await api.request('/products', {
          method: 'POST',
          body: values,
        })
        setSuccess(`Đã thêm món mới "${values.name}".`)
      }

      setModalOpen(false)
      loadProducts()
    } catch (err: unknown) {
      if ((err as { errorFields?: unknown })?.errorFields) return
      setError(getError(err))
    } finally {
      setSubmitting(false)
    }
  }

  async function handleToggleAvailable(id: number, currentAvailable: boolean, name: string) {
    try {
      const nextAvailable = !currentAvailable
      await api.request(`/products/${id}/availability`, {
        method: 'PATCH',
        body: { available: nextAvailable },
      })
      setSuccess(`Đã cập nhật trạng thái món "${name}" sang ${nextAvailable ? 'Còn hàng' : 'Hết hàng'}.`)
      loadProducts()
    } catch (err) {
      setError(getError(err))
    }
  }

  async function handleDelete(id: number, name: string) {
    try {
      setError('')
      setSuccess('')
      await api.request(`/products/${id}`, { method: 'DELETE' })
      setSuccess(`Đã xóa món "${name}".`)
      loadProducts()
    } catch (err) {
      setError(getError(err))
    }
  }

  const columns: TableColumnsType<Product> = [
    {
      title: 'Ảnh',
      dataIndex: 'imageUrl',
      width: 70,
      render: (url: string | null, record: Product) => (
        <div style={{ width: 44, height: 44, borderRadius: 6, overflow: 'hidden', background: '#f5f5f5' }}>
          {url ? (
            <Image
              src={url}
              alt={record.name}
              width={44}
              height={44}
              style={{ objectFit: 'cover' }}
              fallback="/images/logo.png"
            />
          ) : (
            <div style={{ width: '100%', height: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: 10, color: '#aaa' }}>
              No img
            </div>
          )}
        </div>
      ),
    },
    {
      title: 'Tên sản phẩm',
      dataIndex: 'name',
      render: (name: string, record: Product) => (
        <div>
          <strong style={{ fontSize: 14 }}>{name}</strong>
          <br />
          <code style={{ fontSize: 11, color: '#888' }}>{record.slug}</code>
        </div>
      ),
    },
    {
      title: 'Danh mục',
      dataIndex: 'categoryName',
      width: 140,
      render: (cat: string) => <Tag color="volcano">{cat}</Tag>,
    },
    {
      title: 'Giá bán',
      dataIndex: 'price',
      width: 120,
      render: (price: number) => (
        <strong style={{ color: '#b3261e' }}>{price.toLocaleString('vi-VN')} đ</strong>
      ),
    },
    {
      title: 'Trạng thái',
      dataIndex: 'available',
      width: 130,
      render: (available: boolean, record: Product) => (
        <Switch
          checked={available}
          checkedChildren="Còn hàng"
          unCheckedChildren="Hết hàng"
          onChange={() => handleToggleAvailable(record.id, available, record.name)}
        />
      ),
    },
    {
      title: 'Thao tác',
      key: 'actions',
      width: 150,
      align: 'center',
      render: (_, record: Product) => (
        <div style={{ display: 'flex', gap: 8, justifyContent: 'center' }}>
          <Button size="small" onClick={() => openEditModal(record)}>Sửa</Button>
          <Popconfirm
            title="Xác nhận xóa món?"
            description={`Bạn có chắc muốn xóa món "${record.name}"?`}
            onConfirm={() => handleDelete(record.id, record.name)}
            okText="Xóa"
            cancelText="Hủy"
            okButtonProps={{ danger: true }}
          >
            <Button size="small" danger>Xóa</Button>
          </Popconfirm>
        </div>
      ),
    },
  ]

  return (
    <>
      <div className="section-heading">
        <div>
          <div className="breadcrumb">Quản trị <Icon name="chevron" size={13}/> Thực đơn</div>
          <h1 id="page-title" tabIndex={-1}>Quản lý sản phẩm</h1>
          <p>Thêm mới món, cập nhật giá bán, hình ảnh và trạng thái còn/hết hàng.</p>
        </div>
        <span className="section-icon"><Icon name="cup" size={25}/></span>
      </div>

      {error && <Notice kind="error">{error}</Notice>}
      {success && <Notice kind="success">{success}</Notice>}

      <section className="content-card">
        {/* Toolbar & Filter */}
        <div className="customer-toolbar" style={{ marginBottom: 16 }}>
          <div>
            <h2>Danh sách đồ uống</h2>
            <span>{productData?.totalElements ?? 0} sản phẩm</span>
          </div>
          <div style={{ display: 'flex', gap: 10 }}>
            <Button icon={<ReloadOutlined />} onClick={loadProducts} loading={loading}>
              Làm mới
            </Button>
            <Button
              type="primary"
              icon={<PlusOutlined />}
              onClick={openCreateModal}
              style={{ background: '#b3261e', borderColor: '#b3261e' }}
            >
              Thêm món mới
            </Button>
          </div>
        </div>

        {/* Filter bar */}
        <form onSubmit={handleSearch} style={{ display: 'flex', gap: 12, marginBottom: 16, flexWrap: 'wrap' }}>
          <Input
            placeholder="Tìm theo tên món hoặc mô tả…"
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            allowClear
            prefix={<SearchOutlined style={{ color: '#aaa' }} />}
            style={{ width: 280 }}
          />

          <Select
            value={selectedCategory}
            onChange={(val) => {
              setSelectedCategory(val)
              setPage(0)
            }}
            style={{ width: 180 }}
            options={[
              { label: 'Tất cả danh mục', value: '' },
              ...categories.map((c) => ({ label: c.name, value: c.slug })),
            ]}
          />

          <Button type="primary" htmlType="submit">
            Tìm kiếm
          </Button>
        </form>

        <Table<Product>
          rowKey="id"
          columns={columns}
          dataSource={productData?.content || []}
          loading={loading}
          pagination={false}
        />

        {productData && productData.totalPages > 1 && (
          <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: 16 }}>
            <Pagination
              current={page + 1}
              pageSize={PAGE_SIZE}
              total={productData.totalElements}
              onChange={(p) => setPage(p - 1)}
              showSizeChanger={false}
            />
          </div>
        )}
      </section>

      {/* Modal Create / Edit */}
      <Modal
        open={modalOpen}
        title={editingProduct ? 'Chỉnh sửa món cà phê' : 'Thêm món cà phê mới'}
        onCancel={() => setModalOpen(false)}
        onOk={handleFormSubmit}
        confirmLoading={submitting}
        okText={editingProduct ? 'Lưu thay đổi' : 'Tạo món mới'}
        cancelText="Hủy"
        width={600}
        okButtonProps={{ style: { background: '#b3261e', borderColor: '#b3261e' } }}
      >
        <Form form={form} layout="vertical" style={{ marginTop: 16 }}>
          <Form.Item
            name="categoryId"
            label="Danh mục"
            rules={[{ required: true, message: 'Vui lòng chọn danh mục' }]}
          >
            <Select
              options={categories.map((c) => ({ label: c.name, value: c.id }))}
              placeholder="Chọn nhóm đồ uống"
            />
          </Form.Item>

          <Form.Item
            name="name"
            label="Tên sản phẩm"
            rules={[{ required: true, message: 'Vui lòng nhập tên sản phẩm' }, { max: 200 }]}
          >
            <Input placeholder="Ví dụ: Cà Phê Muối Sữa Dừa, Trà Đào Cam Sả..." />
          </Form.Item>

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 16 }}>
            <Form.Item
              name="price"
              label="Giá bán (VND)"
              rules={[{ required: true, message: 'Vui lòng nhập giá bán' }]}
            >
              <InputNumber
                min={0}
                step={1000}
                style={{ width: '100%' }}
                formatter={(val) => `${val}`.replace(/\B(?=(\d{3})+(?!\d))/g, ',')}
              />
            </Form.Item>

            <Form.Item
              name="displayOrder"
              label="Thứ tự hiển thị"
            >
              <InputNumber min={0} max={999} style={{ width: '100%' }} />
            </Form.Item>
          </div>

          <Form.Item
            name="imageUrl"
            label="Đường dẫn ảnh (URL)"
          >
            <Input placeholder="https://..." />
          </Form.Item>

          <Form.Item
            name="description"
            label="Mô tả hương vị / Thành phần"
          >
            <Input.TextArea
              rows={3}
              placeholder="Thơm nồng, vị ngọt dịu của sữa đặc kết hợp lớp kem mặn béo ngậy..."
            />
          </Form.Item>

          <Form.Item
            name="available"
            label="Trạng thái kinh doanh"
            valuePropName="checked"
          >
            <Switch checkedChildren="Còn hàng" unCheckedChildren="Hết hàng" />
          </Form.Item>
        </Form>
      </Modal>
    </>
  )
}
