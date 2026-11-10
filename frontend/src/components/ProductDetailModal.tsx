import { useEffect, useState } from 'react'
import {
  Avatar,
  Button,
  Divider,
  Empty,
  Input,
  InputNumber,
  List,
  Modal,
  Rate,
  Space,
  Spin,
  Tag,
  message,
} from 'antd'
import { ShoppingCartOutlined, ThunderboltOutlined } from '@ant-design/icons'
import { Notice, getError } from './ui'
import { useAuth } from '../context/AuthContext'
import { useCart } from '../context/CartContext'
import { navigate } from './navigation'
import type { Product, ProductDetail, Review, ReviewPage } from '../types'

interface ProductDetailModalProps {
  productId: number | null
  onClose: () => void
  onOrderNow?: (product: Product) => void
}

export default function ProductDetailModal({ productId, onClose, onOrderNow }: ProductDetailModalProps) {
  const { api, session } = useAuth()
  const { addToCart, setIsCartOpen } = useCart()
  const [product, setProduct] = useState<ProductDetail | null>(null)
  const [reviews, setReviews] = useState<Review[]>([])
  const [loading, setLoading] = useState<boolean>(true)
  const [error, setError] = useState<string>('')

  // Ordering options
  const [quantity, setQuantity] = useState<number>(1)
  const [options, setOptions] = useState<string>('')

  // Review form states
  const [rating, setRating] = useState<number>(5)
  const [comment, setComment] = useState<string>('')
  const [submitting, setSubmitting] = useState<boolean>(false)
  const [reviewSuccess, setReviewSuccess] = useState<string>('')
  const [reviewError, setReviewError] = useState<string>('')

  useEffect(() => {
    if (!productId) {
      setProduct(null)
      setReviews([])
      return
    }

    let cancelled = false
    setLoading(true)
    setError('')
    setReviewSuccess('')
    setReviewError('')
    setQuantity(1)
    setOptions('')

    Promise.all([
      api.request<ProductDetail>(`/products/${productId}`, { auth: false }),
      api.request<ReviewPage>(`/reviews/product/${productId}?page=0&size=20`, { auth: false }),
    ])
      .then(([prod, revPage]) => {
        if (!cancelled) {
          setProduct(prod)
          setReviews(revPage.content || [])
        }
      })
      .catch((err) => {
        if (!cancelled) setError(getError(err))
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })

    return () => {
      cancelled = true
    }
  }, [productId, api])

  function handleAddToCart() {
    if (!product) return
    addToCart(product, quantity, options.trim() || undefined)
    message.success(`Đã thêm ${quantity} × ${product.name} vào giỏ hàng!`)
    onClose()
  }

  function handleDirectOrder() {
    if (!product) return
    addToCart(product, quantity, options.trim() || undefined)
    onClose()
    if (onOrderNow) {
      onOrderNow(product)
    } else {
      setIsCartOpen(true)
    }
  }

  async function handleReviewSubmit() {
    if (!productId || submitting) return
    if (rating < 1 || rating > 5) {
      setReviewError('Vui lòng chọn số sao đánh giá từ 1 đến 5.')
      return
    }

    setSubmitting(true)
    setReviewError('')
    setReviewSuccess('')

    try {
      const created = await api.request<Review>('/reviews', {
        method: 'POST',
        body: {
          productId,
          rating,
          comment: comment.trim(),
        },
      })

      setReviewSuccess('Cảm ơn bạn đã gửi đánh giá!')
      setComment('')
      setRating(5)

      setReviews((prev) => [created, ...prev])
      if (product) {
        const newTotal = product.totalReviews + 1
        const newAvg = Math.round(((product.averageRating * product.totalReviews + rating) / newTotal) * 10) / 10
        setProduct({ ...product, averageRating: newAvg, totalReviews: newTotal })
      }
    } catch (err) {
      setReviewError(getError(err))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Modal
      open={productId !== null}
      onCancel={onClose}
      footer={null}
      width={720}
      centered
      destroyOnHidden
      className="product-detail-modal"
    >
      {loading ? (
        <div style={{ textAlign: 'center', padding: '40px 0' }}>
          <Spin size="large" />
          <p style={{ marginTop: 12 }}>Đang tải thông tin món…</p>
        </div>
      ) : error ? (
        <div style={{ padding: 20 }}>
          <Notice kind="error">{error}</Notice>
        </div>
      ) : !product ? (
        <Empty description="Không tìm thấy thông tin sản phẩm" />
      ) : (
        <div className="product-detail-content">
          <div style={{ display: 'flex', gap: 24, flexWrap: 'wrap', marginBottom: 20 }}>
            {/* Image */}
            <div style={{ width: 220, height: 220, borderRadius: 12, overflow: 'hidden', background: '#f8f8f8', flexShrink: 0 }}>
              {product.imageUrl ? (
                <img
                  src={product.imageUrl}
                  alt={product.name}
                  style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                />
              ) : (
                <div style={{ width: '100%', height: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center', background: '#e0dedb', color: '#666' }}>
                  <span>Tu’s Coffee</span>
                </div>
              )}
            </div>

            {/* Info */}
            <div style={{ flex: 1, minWidth: 260 }}>
              <Tag color="volcano" style={{ marginBottom: 8 }}>{product.categoryName}</Tag>
              <h2 style={{ margin: '0 0 8px 0', fontSize: 24, fontWeight: 700 }}>{product.name}</h2>
              <div style={{ fontSize: 22, color: '#b3261e', fontWeight: 700, marginBottom: 12 }}>
                {product.price.toLocaleString('vi-VN')} đ
              </div>

              {/* Rating score */}
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 14 }}>
                <Rate disabled allowHalf value={product.averageRating} style={{ color: '#faad14', fontSize: 16 }} />
                <span style={{ fontWeight: 600 }}>{product.averageRating > 0 ? `${product.averageRating} / 5` : 'Chưa có đánh giá'}</span>
                <span style={{ color: '#888' }}>({product.totalReviews} lượt đánh giá)</span>
              </div>

              <p style={{ color: '#555', lineHeight: 1.6, marginBottom: 16 }}>
                {product.description || 'Hương vị cà phê nguyên chất, thơm lừng đặc trưng của 3T Coffee.'}
              </p>

              {product.available ? (
                <div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginBottom: 12 }}>
                    <span style={{ fontSize: 13, color: '#666' }}>Số lượng:</span>
                    <InputNumber
                      min={1}
                      max={99}
                      value={quantity}
                      onChange={(val) => setQuantity(val || 1)}
                    />
                    <Input
                      placeholder="Ghi chú (ít đá, ít đường…)"
                      value={options}
                      onChange={(e) => setOptions(e.target.value)}
                      style={{ maxWidth: 200 }}
                    />
                  </div>

                  <Space>
                    <Button
                      icon={<ShoppingCartOutlined />}
                      size="large"
                      onClick={handleAddToCart}
                    >
                      Thêm vào giỏ
                    </Button>
                    <Button
                      type="primary"
                      icon={<ThunderboltOutlined />}
                      size="large"
                      style={{ background: '#b3261e', borderColor: '#b3261e' }}
                      onClick={handleDirectOrder}
                    >
                      Đặt ngay
                    </Button>
                  </Space>
                </div>
              ) : (
                <Tag color="default" style={{ fontSize: 13, padding: '4px 8px' }}>
                  Tạm hết món
                </Tag>
              )}
            </div>
          </div>

          <Divider style={{ margin: '16px 0' }} />

          {/* Reviews Section */}
          <div className="product-reviews-section">
            <h3 style={{ fontSize: 18, marginBottom: 12 }}>Đánh giá từ khách hàng</h3>

            {/* Review form */}
            <div style={{ background: '#fcfcfc', border: '1px solid #eee', borderRadius: 8, padding: 16, marginBottom: 20 }}>
              {session ? (
                <div>
                  <h4 style={{ margin: '0 0 8px 0' }}>Gửi cảm nhận của bạn</h4>
                  <div style={{ marginBottom: 10, display: 'flex', alignItems: 'center', gap: 10 }}>
                    <span>Đánh giá:</span>
                    <Rate value={rating} onChange={setRating} style={{ color: '#faad14' }} />
                  </div>
                  <Input.TextArea
                    rows={3}
                    placeholder="Món này hương vị thế nào? Độ ngọt, độ đậm, đá đã vừa ý bạn chưa?"
                    value={comment}
                    onChange={(e) => setComment(e.target.value)}
                    maxLength={1000}
                    showCount
                  />
                  {reviewError && <Notice kind="error">{reviewError}</Notice>}
                  {reviewSuccess && <Notice kind="success">{reviewSuccess}</Notice>}
                  <div style={{ marginTop: 12, textAlign: 'right' }}>
                    <Button
                      type="primary"
                      loading={submitting}
                      onClick={handleReviewSubmit}
                      style={{ background: '#b3261e', borderColor: '#b3261e' }}
                    >
                      Gửi đánh giá
                    </Button>
                  </div>
                </div>
              ) : (
                <div style={{ textAlign: 'center', padding: '10px 0' }}>
                  <p style={{ margin: '0 0 10px 0', color: '#666' }}>
                    Vui lòng đăng nhập để chia sẻ đánh giá của bạn về món này.
                  </p>
                  <Button
                    type="primary"
                    onClick={() => {
                      onClose()
                      navigate('/login?next=/menu')
                    }}
                    style={{ background: '#b3261e', borderColor: '#b3261e' }}
                  >
                    Đăng nhập ngay
                  </Button>
                </div>
              )}
            </div>

            {/* Reviews list */}
            {reviews.length === 0 ? (
              <Empty
                image={Empty.PRESENTED_IMAGE_SIMPLE}
                description="Chưa có đánh giá nào cho món này. Hãy là người đầu tiên thưởng thức và chia sẻ!"
              />
            ) : (
              <List
                dataSource={reviews}
                itemLayout="horizontal"
                renderItem={(rev) => (
                  <List.Item key={rev.id}>
                    <List.Item.Meta
                      avatar={
                        <Avatar style={{ backgroundColor: '#f56a00' }}>
                          {(rev.userName || 'K').charAt(0).toUpperCase()}
                        </Avatar>
                      }
                      title={
                        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                          <span style={{ fontWeight: 600 }}>{rev.userName}</span>
                          <Rate disabled value={rev.rating} style={{ fontSize: 13, color: '#faad14' }} />
                          <span style={{ fontSize: 12, color: '#999' }}>
                            {new Date(rev.createdAt).toLocaleDateString('vi-VN')}
                          </span>
                        </div>
                      }
                      description={rev.comment || <em style={{ color: '#aaa' }}>Đánh giá {rev.rating} sao không kèm nhận xét.</em>}
                    />
                  </List.Item>
                )}
              />
            )}
          </div>
        </div>
      )}
    </Modal>
  )
}
