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
  Spin,
  Tag,
  message,
} from 'antd'
import { MinusOutlined, PlusOutlined, ShoppingCartOutlined, ThunderboltOutlined } from '@ant-design/icons'
import { Notice, getError } from './ui'
import { useAuth } from '../context/AuthContext'
import { useCart } from '../context/CartContext'
import { navigate } from './navigation'
import type { Product, ProductDetail, Review, ReviewPage } from '../types'
import './product-detail-modal.css'

interface ProductDetailModalProps {
  productId: number | null
  onClose: () => void
  onOrderNow?: (product: Product) => void
  standalone?: boolean
}

const REVIEW_EDIT_WINDOW_MS = 7 * 24 * 60 * 60 * 1000

export default function ProductDetailModal({ productId, onClose, onOrderNow, standalone = false }: ProductDetailModalProps) {
  const { api, session } = useAuth()
  const { addToCart, setIsCartOpen, pending: cartPending, loading: cartLoading, error: cartError } = useCart()
  const [product, setProduct] = useState<ProductDetail | null>(null)
  const [reviews, setReviews] = useState<Review[]>([])
  const [loading, setLoading] = useState<boolean>(true)
  const [error, setError] = useState<string>('')

  const [quantity, setQuantity] = useState<number>(1)

  // Review form states
  const [rating, setRating] = useState<number>(5)
  const [comment, setComment] = useState<string>('')
  const [submitting, setSubmitting] = useState<boolean>(false)
  const [reviewSuccess, setReviewSuccess] = useState<string>('')
  const [reviewError, setReviewError] = useState<string>('')
  const [reviewOpen, setReviewOpen] = useState(false)
  const [editingId, setEditingId] = useState<number | null>(null)
  // null while unknown (guest, loading, or the lookup failed): the server still enforces the rule on submit.
  const [canReview, setCanReview] = useState<boolean | null>(null)
  const [imageFailed, setImageFailed] = useState(false)

  useEffect(() => {
    if (!standalone || !product || loading) return
    document.title = `${product.name} | 3T Coffee`
    document.getElementById('product-detail-title')?.focus({ preventScroll: true })
    if (new URLSearchParams(location.search).has('review')) document.getElementById('product-reviews')?.scrollIntoView({ block: 'start' })
  }, [standalone, product, loading])

  const ProductHeading = standalone ? 'h1' : 'h2'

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
    setReviewOpen(standalone && new URLSearchParams(location.search).has('review'))
    setImageFailed(false)
    setComment('')
    setRating(5)
    setQuantity(1)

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

  async function handleAddToCart() {
    if (!product) return
    if (!await addToCart(product, quantity)) return
    message.success(`Đã thêm ${quantity} × ${product.name} vào giỏ hàng!`)
    if (!standalone) onClose()
  }

  async function handleDirectOrder() {
    if (!product) return
    if (!await addToCart(product, quantity)) return
    if (!standalone) onClose()
    if (onOrderNow) {
      onOrderNow(product)
    } else {
      setIsCartOpen(true)
    }
  }

  const userId = session?.user.id
  useEffect(() => {
    setCanReview(null)
    if (!productId || userId === undefined) return
    let cancelled = false
    refreshEligibility(() => cancelled)
    return () => { cancelled = true }
  }, [api, productId, userId])

  function refreshEligibility(isCancelled: () => boolean = () => false) {
    if (!productId || userId === undefined) return
    api.request<{ canReview: boolean }>(`/reviews/eligibility/${productId}`)
      .then((result) => { if (!isCancelled()) setCanReview(result.canReview) })
      .catch(() => { /* Unknown: keep the form available; the server decides on submit. */ })
  }

  function isEditable(review: Review) {
    return userId !== undefined && review.userId === userId && Date.now() - new Date(review.createdAt).getTime() < REVIEW_EDIT_WINDOW_MS
  }

  function startEdit(review: Review) {
    setEditingId(review.id)
    setRating(review.rating)
    setComment(review.comment || '')
    setReviewError('')
    setReviewSuccess('')
    setReviewOpen(true)
    document.getElementById('product-reviews')?.scrollIntoView({ block: 'start' })
  }

  function cancelEdit() {
    setEditingId(null)
    setRating(5)
    setComment('')
    setReviewError('')
    setReviewOpen(false)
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
      if (editingId !== null) {
        const previous = reviews.find((item) => item.id === editingId)
        const updated = await api.request<Review>(`/reviews/${editingId}`, {
          method: 'PUT',
          body: { rating, comment: comment.trim() },
        })
        setReviews((prev) => prev.map((item) => (item.id === updated.id ? updated : item)))
        if (product && previous && product.totalReviews > 0) {
          const total = product.totalReviews
          const average = Math.round(((product.averageRating * total - previous.rating + updated.rating) / total) * 10) / 10
          setProduct({ ...product, averageRating: average })
        }
        setEditingId(null)
        setReviewOpen(false)
        setReviewSuccess('Đã cập nhật đánh giá của bạn.')
      } else {
        const created = await api.request<Review>('/reviews', {
          method: 'POST',
          body: { productId, rating, comment: comment.trim() },
        })
        setReviewSuccess('Cảm ơn bạn đã gửi đánh giá!')
        setReviews((prev) => [created, ...prev])
        if (product) {
          const newTotal = product.totalReviews + 1
          const newAvg = Math.round(((product.averageRating * product.totalReviews + rating) / newTotal) * 10) / 10
          setProduct({ ...product, averageRating: newAvg, totalReviews: newTotal })
        }
        refreshEligibility()
      }
      setComment('')
      setRating(5)
    } catch (err) {
      setReviewError(getError(err))
    } finally {
      setSubmitting(false)
    }
  }

  const content = loading ? (
        <div style={{ textAlign: 'center', padding: '40px 0' }}>
          <Spin size="large" />
          <p style={{ marginTop: 12 }}>Đang tải thông tin món…</p>
        </div>
      ) : error ? (
        <div style={{ padding: 20 }}>
          <Notice kind="error" persist>{error}</Notice>
        </div>
      ) : !product ? (
        <Empty description="Không tìm thấy thông tin sản phẩm" />
      ) : (
        <div className="product-detail-content">
          <div className="product-modal-overview">
            {/* Image */}
            <div className="product-modal-image">
              {product.imageUrl && !imageFailed ? (
                <img
                  src={product.imageUrl}
                  alt={product.name}
                  onError={() => setImageFailed(true)}
                  style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                />
              ) : (
                <div style={{ width: '100%', height: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center', background: '#e0dedb', color: '#666' }}>
                  <span>3T Coffee</span>
                </div>
              )}
            </div>

            {/* Info */}
            <div className="product-modal-info">
              <Tag color="volcano" style={{ marginBottom: 8 }}>{product.categoryName}</Tag>
              <ProductHeading id="product-detail-title" tabIndex={-1}>{product.name}</ProductHeading>
              <div className="product-modal-price">
                {product.price.toLocaleString('vi-VN')} đ
              </div>

              {/* Rating score */}
              <div className="product-modal-rating">
                {product.totalReviews > 0 ? <>
                <Rate disabled allowHalf value={product.averageRating} style={{ color: '#faad14', fontSize: 16 }} />
                <span style={{ fontWeight: 600 }}>{product.averageRating > 0 ? `${product.averageRating} / 5` : 'Chưa có đánh giá'}</span>
                <span style={{ color: '#888' }}>({product.totalReviews} lượt đánh giá)</span>
                </> : <span>Chưa có đánh giá</span>}
              </div>

              <p className="product-modal-description">
                {product.description || 'Hương vị cà phê nguyên chất, thơm lừng đặc trưng của 3T Coffee.'}
              </p>

              {product.available ? (
                <div>
                  <div className="product-modal-quantity-row">
                    <label htmlFor="product-modal-quantity">Số lượng</label>
                    <div className="product-modal-quantity">
                    <Button aria-label="Giảm số lượng" icon={<MinusOutlined/>} disabled={quantity <= 1} onClick={() => setQuantity(value => Math.max(1, value - 1))}/>
                    <InputNumber
                      id="product-modal-quantity"
                      min={1}
                      max={99}
                      precision={0}
                      controls={false}
                      value={quantity}
                      onChange={(val) => setQuantity(val || 1)}
                    />
                    <Button aria-label="Tăng số lượng" icon={<PlusOutlined/>} disabled={quantity >= 99} onClick={() => setQuantity(value => Math.min(99, value + 1))}/>
                    </div>
                  </div>
                  <div className="product-modal-actions">
                    <Button
                      icon={<ShoppingCartOutlined />}
                      size="large"
                      onClick={handleAddToCart}
                      disabled={cartPending || cartLoading}
                    >
                      Thêm vào giỏ
                    </Button>
                    <Button
                      type="primary"
                      icon={<ThunderboltOutlined />}
                      size="large"
                      style={{ background: '#b3261e', borderColor: '#b3261e' }}
                      onClick={handleDirectOrder}
                      disabled={cartPending || cartLoading}
                    >
                      Mua ngay
                    </Button>
                  </div>
                  {cartError && <Notice>{cartError}</Notice>}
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
          <div className="product-reviews-section" id="product-reviews">
            <div className="product-modal-review-heading">
              <h3>Đánh giá từ khách hàng</h3>
              {canReview === false
                ? <span className="product-modal-review-note">Chỉ khách đã nhận món này mới đánh giá được, mỗi lần mua một đánh giá.</span>
                : <Button aria-expanded={reviewOpen} aria-controls="product-modal-review-form" disabled={submitting} onClick={() => setReviewOpen(value => !value)}>{reviewOpen ? 'Thu gọn' : 'Viết đánh giá'}</Button>}
            </div>
            {!reviewOpen && reviewSuccess && <Notice kind="success">{reviewSuccess}</Notice>}

            {/* Review form */}
            {reviewOpen && <div id="product-modal-review-form" className="product-modal-review-form">
              {session ? (
                <div>
                  <h4 style={{ margin: '0 0 8px 0' }}>{editingId !== null ? 'Sửa đánh giá của bạn' : 'Gửi cảm nhận của bạn'}</h4>
                  <div style={{ marginBottom: 10, display: 'flex', alignItems: 'center', gap: 10 }}>
                    <span>Đánh giá:</span>
                    <Rate value={rating} disabled={submitting} onChange={setRating} style={{ color: '#faad14' }} />
                  </div>
                  <Input.TextArea
                    rows={3}
                    placeholder="Món này hương vị thế nào? Độ ngọt, độ đậm, đá đã vừa ý bạn chưa?"
                    value={comment}
                    aria-label="Nhận xét về sản phẩm"
                    disabled={submitting}
                    onChange={(e) => setComment(e.target.value)}
                    maxLength={1000}
                    showCount
                  />
                  {reviewError && <Notice kind="error">{reviewError}</Notice>}
                  {reviewSuccess && <Notice kind="success">{reviewSuccess}</Notice>}
                  <div style={{ marginTop: 28, textAlign: 'right' }}>
                    {editingId !== null && <Button disabled={submitting} onClick={cancelEdit} style={{ marginRight: 8 }}>Hủy</Button>}
                    <Button
                      type="primary"
                      loading={submitting}
                      onClick={handleReviewSubmit}
                      style={{ background: '#b3261e', borderColor: '#b3261e' }}
                    >
                      {editingId !== null ? 'Lưu thay đổi' : 'Gửi đánh giá'}
                    </Button>
                  </div>
                </div>
              ) : (
                <div style={{ textAlign: 'center', padding: '10px 0' }}>
                  <p style={{ margin: '0 0 10px 0', color: '#666' }}>
                    Vui lòng đăng nhập để đánh giá món bạn đã mua.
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
            </div>}

            {/* Reviews list */}
            {reviews.length === 0 ? (
              <Empty
                image={Empty.PRESENTED_IMAGE_SIMPLE}
                description="Chưa có đánh giá"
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
                          {rev.updatedAt && <span style={{ fontSize: 12, color: '#999' }}>(đã chỉnh sửa)</span>}
                          {isEditable(rev) && <Button type="link" size="small" onClick={() => startEdit(rev)} style={{ padding: 0 }}>Sửa</Button>}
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
      )

  return standalone ? <section className="product-detail-standalone">{content}</section> : (
    <Modal
      open={productId !== null}
      onCancel={onClose}
      footer={null}
      width={860}
      title={<span className="sr-only">Chi tiết sản phẩm</span>}
      centered
      destroyOnHidden
      className="product-detail-modal"
    >{content}</Modal>
  )
}
