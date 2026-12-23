import { useEffect, useState } from 'react'
import { useAuth } from '../context/AuthContext'
import { Link } from './navigation'
import type { Product } from '../types'
import './related-products.css'

/** Other dishes from the same category, shown under a product. Renders nothing when there are none. */
export default function RelatedProducts({ productId }: { productId: number }) {
  const { api } = useAuth()
  const [items, setItems] = useState<Product[]>([])

  useEffect(() => {
    let cancelled = false
    setItems([])
    api.request<Product[]>(`/products/${productId}/related?limit=4`, { auth: false })
      .then((related) => { if (!cancelled) setItems(related) })
      .catch(() => { /* a missing suggestion list should never get in the way of the product itself */ })
    return () => { cancelled = true }
  }, [api, productId])

  if (!items.length) return null
  return <section className="related-products" aria-labelledby="related-products-title">
    <h2 id="related-products-title">Có thể bạn cũng thích</h2>
    <ul>
      {items.map((product) => <li key={product.id}>
        <Link href={`/products/${product.id}`} aria-label={`Xem chi tiết ${product.name}`}>
          {product.imageUrl
            ? <img src={product.imageUrl} alt="" loading="lazy" width={160} height={160} />
            : <img src="/images/coffee-placeholder.jpg" alt="" loading="lazy" width={160} height={160} />}
          <strong title={product.name}>{product.name}</strong>
          <span>{product.price.toLocaleString('vi-VN')} đ</span>
        </Link>
      </li>)}
    </ul>
  </section>
}
