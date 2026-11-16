import { useEffect, useState } from 'react'
import { Button, Result, Spin, Tag, message } from 'antd'
import { ShoppingCartOutlined, ThunderboltOutlined } from '@ant-design/icons'
import { Link } from '../components/navigation'
import { getError, Notice } from '../components/ui'
import { useAuth } from '../context/AuthContext'
import { ApiError } from '../services/api'
import type { Product } from '../types'
import './product-detail.css'

export default function ProductDetailPage({ id }: { id: string }) {
  const { api } = useAuth()
  const [messageApi, contextHolder] = message.useMessage()
  const [product, setProduct] = useState<Product | null>(null)
  const [loading, setLoading] = useState(true)
  const [notFound, setNotFound] = useState(false)
  const [error, setError] = useState('')
  const [attempt, setAttempt] = useState(0)
  const [imageFailed, setImageFailed] = useState(false)

  useEffect(() => {
    let cancelled = false
    setLoading(true)
    setProduct(null)
    setError('')
    setNotFound(false)
    setImageFailed(false)
    api.request<Product>(`/products/${id}`, { auth: false })
      .then(value => { if (!cancelled) setProduct(value) })
      .catch((err: unknown) => {
        if (cancelled) return
        if (err instanceof ApiError && err.status === 404) setNotFound(true)
        else setError(getError(err))
      })
      .finally(() => { if (!cancelled) setLoading(false) })
    return () => { cancelled = true }
  }, [api, id, attempt])

  useEffect(() => {
    if (!product) return
    document.title = `${product.name} | 3T Coffee`
    document.getElementById('page-title')?.focus({ preventScroll: true })
  }, [product])

  return <main id="main-content" className="product-detail-page">
    {contextHolder}
    <Link href="/menu" className="product-back-link">← Quay lại thực đơn</Link>
    {loading ? <div className="menu-loading" role="status"><Spin size="large"/><p>Đang tải sản phẩm…</p></div>
      : notFound ? <Result status="404" title="Không tìm thấy sản phẩm" subTitle="Sản phẩm không tồn tại hoặc đã ngừng hiển thị." extra={<Link href="/menu">Xem thực đơn</Link>}/>
      : error ? <div className="product-detail-error"><Notice kind="error">{error}</Notice><Button onClick={() => setAttempt(value => value + 1)}>Thử lại</Button></div>
      : product && <article className="product-detail-card">
        <div className="product-detail-image">
          {product.imageUrl && !imageFailed
            ? <img src={product.imageUrl} alt={product.name} onError={() => setImageFailed(true)}/>
            : <div className="product-detail-placeholder"><strong>3T Coffee</strong><span>Hình ảnh đang cập nhật</span></div>}
        </div>
        <div className="product-detail-info">
          <p className="product-detail-category">{product.categoryName}</p>
          <h1 id="page-title" tabIndex={-1}>{product.name}</h1>
          <Tag color={product.available ? 'green' : 'default'}>{product.available ? 'Đang phục vụ' : 'Ngừng phục vụ'}</Tag>
          <p className="product-detail-price">{new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(product.price)}</p>
          <h2>Thông tin sản phẩm</h2>
          <p className="product-detail-description">{product.description?.trim() || 'Thông tin sản phẩm đang được cập nhật.'}</p>
          <div className="product-detail-actions">
            <Button size="large" icon={<ShoppingCartOutlined/>} disabled={!product.available} onClick={() => messageApi.info('Chức năng giỏ hàng đang được cập nhật.')}>
              Thêm vào giỏ
            </Button>
            <Button type="primary" size="large" icon={<ThunderboltOutlined/>} disabled={!product.available} onClick={() => messageApi.info('Chức năng mua hàng đang được cập nhật.')}>
              Mua ngay
            </Button>
          </div>
        </div>
      </article>}
  </main>
}
