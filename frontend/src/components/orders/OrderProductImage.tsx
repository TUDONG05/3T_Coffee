import { useState } from 'react'

export default function OrderProductImage({ src, name }: { src: string | null, name: string }) {
  const [failed, setFailed] = useState(false)
  return src && !failed
    ? <img className="order-product-image" src={src} alt={name} loading="lazy" onError={() => setFailed(true)}/>
    : <span className="order-product-image order-product-placeholder" aria-label={`Ảnh ${name} chưa có`}>3T</span>
}
