import { useEffect, useState } from 'react'
import { Avatar, Button, Divider, Empty, Input, List, Modal, Rate, Spin, Tag } from 'antd'
import { Notice, getError } from './ui'
import { useAuth } from '../context/AuthContext'
import { navigate } from './navigation'
import type { Product, ProductDetail, Review, ReviewPage } from '../types'

interface ProductDetailModalProps {
  productId: number | null
  onClose: () => void
  onOrderNow?: (product: Product) => void
}

export default function ProductDetailModal({ productId, onClose, onOrderNow }: ProductDetailModalProps) {
  const { api, session } = useAuth()
  const [product, setProduct] = useState<ProductDetail | null>(null)
  const [reviews, setReviews] = useState<Review[]>([])
  const [loading, setLoading] = useState<boolean>(true)
  const [error, setError] = useState<string>('')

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

      // Add to list and update product stats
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

              <div>
                {onOrderNow ? (
                  <Button
                    type="primary"
                    size="large"
                    style={{ background: '#b3261e', borderColor: '#b3261e' }}
                    onClick={() => {
                      onClose()
                      onOrderNow(product)
                    }}
                  >
                    Đặt món này ngay
                  </Button>
                ) : (
                  <Tag color={product.available ? 'success' : 'default'} style={{ fontSize: 13, padding: '4px 8px' }}>
                    {product.available ? 'Đang phục vụ' : 'Tạm hết món'}
                  </Tag>
                )}
              </div>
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
                    style={{ marginBottom: 12 }}
                  />
                  {reviewError && <Notice kind="error">{reviewError}</Notice>}
                  {reviewSuccess && <Notice kind="success">{reviewSuccess}</Notice>}
                  <Button
                    type="primary"
                    onClick={handleReviewSubmit}
                    loading={submitting}
                    disabled={submitting}
                    style={{ background: '#b3261e', borderColor: '#b3261e' }}
                  >
                    Gửi đánh giá
                  </Button>
                </div>
              ) : (
                <div style={{ textAlign: 'center', padding: '10px 0' }}>
                  <p style={{ margin: '0 0 10px 0', color: '#666' }}>Bạn đã thưởng thức món này? Hãy đăng nhập để viết đánh giá.</p>
                  <Button type="default" onClick={() => navigate('/login')}>Đăng nhập để đánh giá</Button>
                </div>
              )}
            </div>

            {/* Reviews List */}
            {reviews.length === 0 ? (
              <Empty description="Chưa có đánh giá nào cho món này. Hãy là người đầu tiên chia sẻ cảm nhận!" />
            ) : (
              <List
                itemLayout="horizontal"
                dataSource={reviews}
                renderItem={(item) => (
                  <List.Item style={{ padding: '12px 0' }}>
                    <List.Item.Meta
                      avatar={<Avatar style={{ backgroundColor: '#b3261e' }}>{item.userName.charAt(0).toUpperCase()}</Avatar>}
                      title={
                        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                          <span style={{ fontWeight: 600 }}>{item.userName}</span>
                          <Rate disabled value={item.rating} style={{ fontSize: 13, color: '#faad14' }} />
                        </div>
                      }
                      description={
                        <div>
                          <p style={{ margin: '4px 0', color: '#333' }}>{item.comment || 'Khách hàng không để lại nhận xét văn bản.'}</p>
                          <small style={{ color: '#999' }}>
                            {new Date(item.createdAt).toLocaleDateString('vi-VN')}
                          </small>
                        </div>
                      }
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
