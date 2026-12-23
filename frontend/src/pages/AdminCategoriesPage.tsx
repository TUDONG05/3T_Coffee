import { useEffect, useState } from 'react'
import { Button, Form, Input, InputNumber, Modal, Popconfirm, Table } from 'antd'
import type { TableColumnsType } from 'antd'
import ExportButton from '../components/ExportButton'
import { cardColumns } from '../services/table'
import { PlusOutlined, ReloadOutlined } from '@ant-design/icons'
import { Notice, getError } from '../components/ui'
import { useAuth } from '../context/AuthContext'
import type { Category } from '../types'

export default function AdminCategoriesPage() {
  const { api } = useAuth()
  const [categories, setCategories] = useState<Category[]>([])
  const [page, setPage] = useState(1)
  const [loading, setLoading] = useState<boolean>(true)
  const [error, setError] = useState<string>('')
  const [success, setSuccess] = useState<string>('')
  const [modalOpen, setModalOpen] = useState<boolean>(false)
  const [editingCategory, setEditingCategory] = useState<Category | null>(null)
  const [submitting, setSubmitting] = useState<boolean>(false)
  const [form] = Form.useForm()

  function loadCategories() {
    setLoading(true)
    setError('')
    api.request<Category[]>('/categories', { auth: false })
      .then((data) => {
        setCategories(data || [])
        setPage(current => Math.min(current, Math.max(1, Math.ceil((data?.length ?? 0) / 10))))
      })
      .catch((err) => {
        setError(getError(err))
      })
      .finally(() => {
        setLoading(false)
      })
  }

  useEffect(() => {
    loadCategories()
  }, [])

  async function loadExportRows() {
    return [
      ['Mã', 'Tên danh mục', 'Đường dẫn', 'Số món'],
      ...categories.map((category) => [category.id, category.name, category.slug, category.productCount ?? 0]),
    ]
  }

  function openCreateModal() {
    setEditingCategory(null)
    form.resetFields()
    form.setFieldsValue({ displayOrder: categories.length + 1 })
    setModalOpen(true)
  }

  function openEditModal(record: Category) {
    setEditingCategory(record)
    form.setFieldsValue({
      name: record.name,
      slug: record.slug,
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

      if (editingCategory) {
        await api.request(`/categories/${editingCategory.id}`, {
          method: 'PUT',
          body: values,
        })
        setSuccess(`Đã cập nhật danh mục "${values.name}".`)
      } else {
        await api.request('/categories', {
          method: 'POST',
          body: values,
        })
        setSuccess(`Đã thêm danh mục mới "${values.name}".`)
      }

      setModalOpen(false)
      loadCategories()
    } catch (err: unknown) {
      if ((err as { errorFields?: unknown })?.errorFields) return
      setError(getError(err))
    } finally {
      setSubmitting(false)
    }
  }

  async function handleDelete(id: number, name: string) {
    try {
      setError('')
      setSuccess('')
      await api.request(`/categories/${id}`, { method: 'DELETE' })
      setSuccess(`Đã xóa danh mục "${name}".`)
      loadCategories()
    } catch (err) {
      setError(getError(err))
    }
  }

  const columns: TableColumnsType<Category> = [
    { title: 'ID', dataIndex: 'id', width: 70, align: 'center' },
    { title: 'Tên danh mục', dataIndex: 'name', render: (val) => <strong>{val}</strong> },
    { title: 'Đường dẫn (slug)', dataIndex: 'slug', render: (val) => <code>{val}</code> },
    { title: 'Số món', dataIndex: 'productCount', width: 100, align: 'center', render: (val) => val ?? 0 },
    {
      title: 'Thao tác',
      key: 'actions',
      width: 160,
      align: 'center',
      render: (_, record) => (
        <div style={{ display: 'flex', gap: 8, justifyContent: 'center' }}>
          <Button size="small" onClick={() => openEditModal(record)}>Sửa</Button>
          <Popconfirm
            title="Xác nhận xóa danh mục?"
            description={`Bạn có chắc muốn xóa "${record.name}"? Danh mục đang có sản phẩm sẽ không thể xóa.`}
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
      <h1 id="page-title" className="sr-only" tabIndex={-1}>Quản lý danh mục sản phẩm</h1>

      {error && <Notice kind="error">{error}</Notice>}
      {success && <Notice kind="success">{success}</Notice>}

      <section className="content-card">
        <div className="customer-toolbar" style={{ marginBottom: 16 }}>

          <div style={{ display: 'flex', gap: 10 }}>
            <Button icon={<ReloadOutlined />} onClick={loadCategories} loading={loading}>
              Làm mới
            </Button>
            <ExportButton name="danh-muc" load={loadExportRows} />
            <Button
              type="primary"
              icon={<PlusOutlined />}
              onClick={openCreateModal}
              style={{ background: '#b3261e', borderColor: '#b3261e' }}
            >
              Thêm danh mục
            </Button>
          </div>
        </div>

        <Table<Category>
          rowKey="id"
          columns={cardColumns(columns)}
        className="card-table"
          dataSource={categories}
          loading={loading}
          pagination={{
            current: page,
            pageSize: 10,
            total: categories.length,
            hideOnSinglePage: false,
            showSizeChanger: false,
            disabled: loading,
            onChange: setPage,
            showTotal: (total, range) => `Hiển thị ${range[0]}–${range[1]} trên ${total} danh mục`,
          }}
        />
      </section>

      <Modal
        open={modalOpen}
        title={editingCategory ? 'Chỉnh sửa danh mục' : 'Thêm danh mục mới'}
        onCancel={() => setModalOpen(false)}
        onOk={handleFormSubmit}
        confirmLoading={submitting}
        okText={editingCategory ? 'Lưu thay đổi' : 'Tạo danh mục'}
        cancelText="Hủy"
        okButtonProps={{ style: { background: '#b3261e', borderColor: '#b3261e' } }}
      >
        <Form form={form} layout="vertical" style={{ marginTop: 16 }}>
          <Form.Item
            name="name"
            label="Tên danh mục"
            rules={[{ required: true, message: 'Vui lòng nhập tên danh mục' }, { max: 100 }]}
          >
            <Input placeholder="Ví dụ: Cà Phê, Trà Sữa, Đồ Ăn Vặt..." />
          </Form.Item>

          <Form.Item
            name="slug"
            label="Đường dẫn slug (tùy chọn)"
            extra="Nếu để trống, hệ thống sẽ tự động tạo từ tên danh mục."
          >
            <Input placeholder="vi-du-ca-phe" />
          </Form.Item>

          <Form.Item
            name="displayOrder"
            label="Thứ tự hiển thị"
            rules={[{ required: true, message: 'Vui lòng nhập số thứ tự' }]}
          >
            <InputNumber min={0} max={999} style={{ width: '100%' }} />
          </Form.Item>
        </Form>
      </Modal>
    </>
  )
}
