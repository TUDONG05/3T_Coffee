import ProductDetailModal from '../components/ProductDetailModal'
import { Link, navigate } from '../components/navigation'

export default function ProductDetailPage({ id }: { id: number }) {
  return <main id="main-content" className="product-detail-page">
    <Link href="/menu" className="product-detail-back">← Quay lại thực đơn</Link>
    <ProductDetailModal productId={id} standalone onClose={() => navigate('/menu')}/>
  </main>
}
