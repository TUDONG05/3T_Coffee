import { useLiveSearch } from '../hooks/useLiveSearch'
import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Button, Form, Image, Input, InputNumber, Modal, Pagination, Popconfirm, Select, Switch, Table, Tag } from 'antd'
import type { TableColumnsType } from 'antd'
import ExportButton from '../components/ExportButton'
import { cardColumns } from '../services/table'
import { fetchAllPages } from '../services/export'
import { PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons'
import { Notice, getError } from '../components/ui'
import { useAuth } from '../context/AuthContext'
import type { Category, Product, ProductPage } from '../types'

const PAGE_SIZE = 10

export default function AdminProductsPage() {
  const { api } = useAuth()
  const requestId = useRef(0)
  useEffect(() => () => { requestId.current += 1 }, [api])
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
  const [imageFile, setImageFile] = useState<File | null>(null)
  const [imagePreview, setImagePreview] = useState<string>('')
  const [imageError, setImageError] = useState<string>('')
  const fileInput = useRef<HTMLInputElement>(null)
  const [form] = Form.useForm()
  const watchedImageUrl = Form.useWatch('imageUrl', form) as string | undefined

  // Load categories once
  useLiveSearch(searchInput, searchQuery, setSearchQuery, setPage)

  useEffect(() => {
    api.request<Category[]>('/categories', { auth: false })
      .then((data) => setCategories(data || []))
      .catch(() => {})
  }, [api])

  // Load admin products
  function loadProducts() {
    const currentRequest = ++requestId.current
    setLoading(true)
    setError('')

    const params = new URLSearchParams()
    if (selectedCategory) params.set('category', selectedCategory)
    if (searchQuery) params.set('q', searchQuery)
    params.set('page', String(page))
    params.set('size', String(PAGE_SIZE))

    api.request<ProductPage>(`/products/admin?${params.toString()}`)
      .then((res) => {
        if (currentRequest !== requestId.current) return
        if (page > 0 && page >= res.totalPages) {
          setPage(Math.max(0, res.totalPages - 1))
          return
        }
        setProductData(res)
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
    loadProducts()
  }, [api, selectedCategory, searchQuery, page])

  function handleSearch(e?: FormEvent) {
    if (e) e.preventDefault()
    setPage(0)
    setSearchQuery(searchInput.trim())
  }

  async function loadExportRows() {
    const products = await fetchAllPages((exportPage, size) => {
      const params = new URLSearchParams()
      if (selectedCategory) params.set('category', selectedCategory)
      if (searchQuery) params.set('q', searchQuery)
      params.set('page', String(exportPage))
      params.set('size', String(size))
      return api.request<ProductPage>(`/products/admin?${params.toString()}`)
    })
    return [
      ['Mã', 'Tên món', 'Danh mục', 'Giá (VND)', 'Mô tả', 'Đang bán', 'Thứ tự hiển thị'],
      ...products.map((product) => [product.id, product.name, product.categoryName, product.price, product.description ?? '', product.available ? 'Có' : 'Không', product.displayOrder ?? '']),
    ]
  }

  function clearChosenImage() {
    if (imagePreview) URL.revokeObjectURL(imagePreview)
    setImageFile(null)
    setImagePreview('')
    setImageError('')
    if (fileInput.current) fileInput.current.value = ''
  }

  function chooseImage(file: File | undefined) {
    if (!file) return
    if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) { setImageError('Chỉ hỗ trợ ảnh JPG, PNG hoặc WebP.'); return }
    if (file.size > 2 * 1024 * 1024) { setImageError('Ảnh quá lớn. Vui lòng chọn ảnh nhỏ hơn 2 MB.'); return }
    if (imagePreview) URL.revokeObjectURL(imagePreview)
    setImageError('')
    setImageFile(file)
    setImagePreview(URL.createObjectURL(file))
  }

  function openCreateModal() {
    setEditingProduct(null)
    clearChosenImage()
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
    clearChosenImage()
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

      let productId: number
      if (editingProduct) {
        await api.request(`/products/${editingProduct.id}`, {
          method: 'PUT',
          body: values,
        })
        productId = editingProduct.id
        setSuccess(`Đã cập nhật món "${values.name}".`)
      } else {
        const created = await api.request<{ id: number }>('/products', {
          method: 'POST',
          body: values,
        })
        productId = created.id
        setSuccess(`Đã thêm món mới "${values.name}".`)
      }

      if (imageFile) {
        // The product exists by now, so a failed upload must not look like a failed save.
        try {
          const upload = new FormData()
          upload.append('file', imageFile)
          await api.request(`/products/${productId}/image`, { method: 'PUT', body: upload })
        } catch (uploadError: unknown) {
          setSuccess('')
          setError(`Đã lưu món "${values.name}" nhưng chưa tải được ảnh: ${getError(uploadError)}`)
        }
      }

      clearChosenImage()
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
      <h1 id="page-title" className="sr-only" tabIndex={-1}>Quản lý sản phẩm</h1>

      {error && <Notice kind="error">{error}</Notice>}
      {success && <Notice kind="success">{success}</Notice>}

      <section className="content-card">
        {/* Filter bar */}
        <form onSubmit={handleSearch} style={{ display: 'flex', gap: 12, marginBottom: 16, flexWrap: 'wrap' }}>
          <Input
            placeholder="Tìm theo tên món hoặc mô tả…"
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            allowClear
            prefix={<SearchOutlined style={{ color: '#aaa' }} />}
            style={{ flex: '1 1 240px', minWidth: 0 }}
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

          <Button icon={<ReloadOutlined />} onClick={loadProducts} loading={loading}>
            Làm mới
          </Button>
          <ExportButton name="san-pham" load={loadExportRows} />
          <Button
            type="primary"
            icon={<PlusOutlined />}
            onClick={openCreateModal}
            style={{ background: '#b3261e', borderColor: '#b3261e' }}
          >
            Thêm món mới
          </Button>
        </form>

        <Table<Product>
          rowKey="id"
          columns={cardColumns(columns)}
        className="card-table"
          dataSource={productData?.content || []}
          loading={loading}
          pagination={false}
        />

        {productData && (
          <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: 16 }}>
            <Pagination
              current={page + 1}
              pageSize={PAGE_SIZE}
              total={productData.totalElements}
              onChange={(p) => setPage(p - 1)}
              showSizeChanger={false}
              hideOnSinglePage={false}
              disabled={loading}
              showTotal={(total, range) => `Hiển thị ${range[0]}–${range[1]} trên ${total} sản phẩm`}
            />
          </div>
        )}
      </section>

      {/* Modal Create / Edit */}
      <Modal
        open={modalOpen}
        title={editingProduct ? 'Chỉnh sửa món cà phê' : 'Thêm món cà phê mới'}
        onCancel={() => { clearChosenImage(); setModalOpen(false) }}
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

          <Form.Item label="Ảnh sản phẩm" validateStatus={imageError ? 'error' : undefined} help={imageError || 'JPG, PNG hoặc WebP, tối đa 2 MB. Bỏ trống để giữ ảnh hiện tại.'}>
            <div style={{ display: 'flex', gap: 14, alignItems: 'center' }}>
              {imagePreview || watchedImageUrl
                ? <img src={imagePreview || watchedImageUrl} alt="Ảnh sản phẩm" width={72} height={72}
                    style={{ objectFit: 'cover', borderRadius: 8, border: '1px solid #eee' }} />
                : <div aria-hidden="true" style={{ width: 72, height: 72, borderRadius: 8, border: '1px dashed #ccc', display: 'grid', placeItems: 'center', color: '#aaa', fontSize: 12 }}>Chưa có ảnh</div>}
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                <Button onClick={() => fileInput.current?.click()}>{imageFile ? 'Chọn ảnh khác' : 'Tải ảnh từ máy'}</Button>
                {imageFile && <Button type="text" onClick={clearChosenImage}>Bỏ ảnh đã chọn</Button>}
              </div>
              <input ref={fileInput} type="file" accept="image/jpeg,image/png,image/webp" hidden
                onChange={(event) => chooseImage(event.target.files?.[0])} />
            </div>
          </Form.Item>

          {/* Not editable: kept so saving the other fields does not wipe the product's current image. */}
          <Form.Item name="imageUrl" hidden>
            <Input />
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
