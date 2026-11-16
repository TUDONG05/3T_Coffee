import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { Button, Card, Col, Empty, Input, Pagination, Row, Select, Spin } from 'antd'
import { SearchOutlined } from '@ant-design/icons'
import ProductDetailModal from '../components/ProductDetailModal'
import { Notice, getError } from '../components/ui'
import { useAuth } from '../context/AuthContext'
import type { Category, ProductPage } from '../types'

const PAGE_SIZE = 12

export default function MenuPage() {
  const { api } = useAuth()
  const [categories, setCategories] = useState<Category[]>([])
  const [selectedCategory, setSelectedCategory] = useState<string>('')
  const [searchInput, setSearchInput] = useState<string>('')
  const [searchQuery, setSearchQuery] = useState<string>('')
  const [sortOption, setSortOption] = useState<string>('default')
  const [page, setPage] = useState<number>(0)
  const [productData, setProductData] = useState<ProductPage | null>(null)
  const [loading, setLoading] = useState<boolean>(true)
  const [error, setError] = useState<string>('')
  const [detailProductId, setDetailProductId] = useState<number | null>(null)

  // Load categories once
  useEffect(() => {
    let cancelled = false
    api.request<Category[]>('/categories', { auth: false })
      .then((cats) => {
        if (!cancelled && Array.isArray(cats)) {
          setCategories(cats)
        }
      })
      .catch(() => {
        // Fallback silently if categories fail to load
      })
    return () => { cancelled = true }
  }, [api])

  // Load products when filters change
  useEffect(() => {
    let cancelled = false
    setLoading(true)
    setError('')

    const params = new URLSearchParams()
    if (selectedCategory) params.set('category', selectedCategory)
    if (searchQuery) params.set('q', searchQuery)
    if (sortOption && sortOption !== 'default') params.set('sort', sortOption)
    params.set('page', String(page))
    params.set('size', String(PAGE_SIZE))

    api.request<ProductPage>(`/products?${params.toString()}`, { auth: false })
      .then((res) => {
        if (!cancelled) {
          setProductData(res)
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(getError(err))
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false)
        }
      })

    return () => { cancelled = true }
  }, [api, selectedCategory, searchQuery, sortOption, page])

  function handleSearch(e?: FormEvent) {
    if (e) e.preventDefault()
    setPage(0)
    setSearchQuery(searchInput.trim())
  }

  function handleCategoryChange(val: string) {
    setSelectedCategory(val)
    setPage(0)
  }

  function handleSortChange(val: string) {
    setSortOption(val)
    setPage(0)
  }

  const categoryOptions = [
    { label: 'Tất cả danh mục', value: '' },
    ...categories.map((c) => ({ label: c.name, value: c.slug })),
  ]

  const sortOptions = [
    { label: 'Mặc định', value: 'default' },
    { label: 'Giá tăng dần', value: 'price-asc' },
    { label: 'Giá giảm dần', value: 'price-desc' },
    { label: 'Tên A-Z', value: 'name-asc' },
  ]

  return (
    <main id="main-content" className="menu-page">
      <div className="menu-container">
        {/* Header Section */}
        <header className="menu-header">
          <div className="menu-header-left">
            <h1 id="page-title" tabIndex={-1}>Thực đơn</h1>
            <p className="menu-subtitle">Cà phê quen, hương vị bạn thích.</p>
          </div>
          <div className="menu-header-right">
            <span className="product-count">
              {productData ? `${productData.totalElements} sản phẩm` : ''}
            </span>
          </div>
        </header>

        {/* Filter Bar */}
        <form className="menu-filter-bar" onSubmit={handleSearch}>
          <div className="filter-item filter-search">
            <label htmlFor="menu-search-input">Tìm món</label>
            <Input
              id="menu-search-input"
              placeholder="Tên món hoặc hương vị…"
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              allowClear
              prefix={<SearchOutlined style={{ color: '#aaa' }} />}
            />
          </div>

          <div className="filter-item filter-category">
            <label htmlFor="menu-category-select">Danh mục</label>
            <Select
              id="menu-category-select"
              value={selectedCategory}
              onChange={handleCategoryChange}
              options={categoryOptions}
              popupMatchSelectWidth={false}
            />
          </div>

          <div className="filter-item filter-sort">
            <label htmlFor="menu-sort-select">Sắp xếp</label>
            <Select
              id="menu-sort-select"
              value={sortOption}
              onChange={handleSortChange}
              options={sortOptions}
              popupMatchSelectWidth={false}
            />
          </div>

          <div className="filter-item filter-action">
            <Button
              type="primary"
              htmlType="submit"
              className="menu-search-btn"
            >
              Tìm kiếm
            </Button>
          </div>
        </form>

        {/* Error Alert */}
        {error && (
          <div className="menu-error">
            <Notice kind="error">{error}</Notice>
          </div>
        )}

        {/* Content Section */}
        {loading ? (
          <div className="menu-loading" role="status">
            <Spin size="large" />
            <p>Đang tải thực đơn…</p>
          </div>
        ) : !productData || productData.content.length === 0 ? (
          <div className="menu-empty">
            <Empty description="Không tìm thấy món phù hợp" />
          </div>
        ) : (
          <>
            <Row gutter={[20, 24]} className="product-grid">
              {productData.content.map((product) => (
                <Col xs={24} sm={12} md={8} lg={6} key={product.id}>
                  <Card
                    hoverable
                    className="product-card"
                    onClick={() => setDetailProductId(product.id)}
                    styles={{ body: { padding: '16px 18px 20px' } }}
                    cover={
                      <div className="product-card-cover">
                        {product.imageUrl ? (
                          <img
                            alt={product.name}
                            src={product.imageUrl}
                            className="product-card-img"
                            loading="lazy"
                            onError={(e) => {
                              const target = e.currentTarget
                              target.style.display = 'none'
                              const placeholder = target.parentElement?.querySelector('.product-card-placeholder') as HTMLElement | null
                              if (placeholder) placeholder.style.display = 'flex'
                            }}
                          />
                        ) : null}
                        <div
                          className="product-card-placeholder"
                          style={{ display: product.imageUrl ? 'none' : 'flex' }}
                        >
                          <span className="placeholder-brand">Tu’s Coffee</span>
                          <span className="placeholder-sub">Hình ảnh đang cập nhật</span>
                        </div>
                      </div>
                    }
                  >
                    <div className="product-card-category">{product.categoryName}</div>
                    <h3 className="product-card-name" title={product.name}>{product.name}</h3>
                    <div className="product-card-footer">
                      <span className="product-card-price">
                        {product.price.toLocaleString('vi-VN')} đ
                      </span>
                      <span className="product-card-action">Xem chi tiết</span>
                    </div>
                  </Card>
                </Col>
              ))}
            </Row>

            {/* Pagination */}
            {productData.totalPages > 1 && (
              <div className="menu-pagination">
                <Pagination
                  current={page + 1}
                  pageSize={PAGE_SIZE}
                  total={productData.totalElements}
                  onChange={(p) => {
                    setPage(p - 1)
                    window.scrollTo({ top: 0, behavior: 'smooth' })
                  }}
                  showSizeChanger={false}
                />
              </div>
            )}
          </>
        )}
      </div>

      <ProductDetailModal
        productId={detailProductId}
        onClose={() => setDetailProductId(null)}
      />
    </main>
  )
}
